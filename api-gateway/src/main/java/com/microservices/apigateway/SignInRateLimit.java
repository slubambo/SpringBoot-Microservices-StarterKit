package com.microservices.apigateway;

import java.net.InetSocketAddress;

import reactor.core.publisher.Mono;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.support.ipresolver.RemoteAddressResolver;
import org.springframework.cloud.gateway.support.ipresolver.XForwardedRemoteAddressResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Slows down password guessing. Each client address gets a number of attempts per minute to sign
 * in, sign up, or do anything else with passwords and emails under /auth. The count is kept in Valkey, so all copies of the gateway share it.
 * If Valkey is down, requests are let through rather than locking everyone out.
 */
@Component
@Profile("rate-limit")
class SignInRateLimit implements GlobalFilter, Ordered {

	/** Matched the same way as the route, so an unusual spelling of the path does not get around the limit. */
	private static final PathPattern LIMITED_PATHS = PathPatternParser.defaultInstance.parse("/auth/**");

	private final RedisRateLimiter limiter;

	private final RemoteAddressResolver addresses;

	/**
	 * @param trustedProxies how many proxies of your own are in front of the gateway. Each adds
	 * the address it saw to the end of X-Forwarded-For. Anything before that comes from the
	 * client, who could have made it up.
	 */
	SignInRateLimit(RedisRateLimiter signInLimiter,
			@Value("${app.sign-in-limit.trusted-proxies}") int trustedProxies) {
		this.limiter = signInLimiter;
		this.addresses = trustedProxies > 0 ? XForwardedRemoteAddressResolver.maxTrustedIndex(trustedProxies)
				: new RemoteAddressResolver() {
				};
	}

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
		if (!isLimited(exchange.getRequest())) {
			return chain.filter(exchange);
		}
		return limiter.isAllowed("sign-in", clientAddress(exchange)).flatMap(answer -> answer.isAllowed()
				? chain.filter(exchange)
				: Mono.error(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS)));
	}

	/** Before the gateway looks for a service to send the request to. */
	@Override
	public int getOrder() {
		return Ordered.HIGHEST_PRECEDENCE;
	}

	private static boolean isLimited(ServerHttpRequest request) {
		return request.getMethod() == HttpMethod.POST
				&& LIMITED_PATHS.matches(request.getPath().pathWithinApplication())
				&& !request.getPath().value().equals(ServiceTokens.SIGN_OUT); // Cannot be used to guess passwords
	}

	private String clientAddress(ServerWebExchange exchange) {
		InetSocketAddress address = addresses.resolve(exchange);
		return address == null ? "unknown" : address.getHostString();
	}


	@Configuration(proxyBeanMethods = false)
	@Profile("rate-limit")
	static class LimiterConfiguration {

		/** An attempt costs 60 tokens. A client can save up enough for a minute's attempts, and gets them back over a minute. */
		@Bean
		RedisRateLimiter signInLimiter(@Value("${app.sign-in-limit.attempts-per-minute}") int attemptsPerMinute) {
			Assert.isTrue(attemptsPerMinute > 0, "app.sign-in-limit.attempts-per-minute must be at least 1");
			return new RedisRateLimiter(attemptsPerMinute, 60L * attemptsPerMinute, 60);
		}

	}

}
