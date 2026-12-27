package com.microservices.apigateway;

import java.net.InetSocketAddress;
import java.util.Set;

import reactor.core.publisher.Mono;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;

/**
 * Slows down password guessing. Each client address gets a number of sign-in and sign-up
 * attempts per minute. The count is kept in Valkey, so all copies of the gateway share it.
 * If Valkey is down, requests are let through rather than locking everyone out.
 */
@Component
@Profile("rate-limit")
class SignInRateLimit implements GlobalFilter, Ordered {

	private static final Set<String> LIMITED_PATHS = Set.of("/auth/sign-in", "/auth/sign-up");

	private final RedisRateLimiter limiter;

	SignInRateLimit(RedisRateLimiter signInLimiter) {
		this.limiter = signInLimiter;
	}

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
		if (!isLimited(exchange.getRequest())) {
			return chain.filter(exchange);
		}
		return limiter.isAllowed("sign-in", clientAddress(exchange.getRequest())).flatMap(answer -> answer.isAllowed()
				? chain.filter(exchange)
				: Mono.error(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS)));
	}

	/** Before the gateway looks for a service to send the request to. */
	@Override
	public int getOrder() {
		return Ordered.HIGHEST_PRECEDENCE;
	}

	private static boolean isLimited(ServerHttpRequest request) {
		return request.getMethod() == HttpMethod.POST && LIMITED_PATHS.contains(request.getPath().value());
	}

	private static String clientAddress(ServerHttpRequest request) {
		InetSocketAddress address = request.getRemoteAddress();
		return address == null ? "unknown" : address.getHostString(); // An address reported by a proxy is not resolved
	}

	@Configuration(proxyBeanMethods = false)
	@Profile("rate-limit")
	static class LimiterConfiguration {

		/** A client has 60 tokens, gets one back every second, and pays 60 / attemptsPerMinute for each attempt. */
		@Bean
		RedisRateLimiter signInLimiter(@Value("${app.sign-in-limit.attempts-per-minute}") int attemptsPerMinute) {
			return new RedisRateLimiter(1, 60, Math.max(1, 60 / attemptsPerMinute));
		}

	}

}
