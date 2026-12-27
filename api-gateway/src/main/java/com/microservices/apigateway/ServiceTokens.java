package com.microservices.apigateway;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;

/**
 * The token that clients have only works at the gateway. Before a request goes on to a
 * service, this swaps it for a token that only that service accepts, so that a token which
 * leaks from one service is of no use at another. The user service issues it.
 *
 * <p>This asks for a new token every minute. The user service then refuses anyone who has
 * signed out or was suspended, and puts the user's current roles in the token.
 */
@Component
class ServiceTokens implements GlobalFilter, Ordered {

	private static final Logger log = LoggerFactory.getLogger(ServiceTokens.class);

	private static final Duration TIMEOUT = Duration.ofSeconds(3);

	/** When the user service could not be reached. */
	private static final Duration ASK_AGAIN_AFTER = Duration.ofSeconds(10);

	static final String SIGN_OUT = "/auth/sign-out";

	private record Answer(@JsonProperty("access_token") String token, @JsonProperty("expires_in") long seconds) {
	}

	/** The tokens for each service, by the client's own token. */
	private final Cache<String, Map<String, ServiceToken>> tokens = Caffeine.newBuilder().maximumSize(100_000)
			.expireAfterAccess(Duration.ofMinutes(15)).build();

	private final WebClient client;

	private final String thisService;

	private final String secret;

	private final Duration checkEvery;

	ServiceTokens(WebClient.Builder client, @Value("${app.security.token-uri}") String tokenUri,
			@Value("${spring.application.name}") String thisService,
			@Value("${app.security.service-secret}") String secret,
			@Value("${app.security.check-sign-in-every}") Duration checkEvery) {
		this.client = client.baseUrl(tokenUri).build();
		this.thisService = thisService;
		this.secret = secret;
		this.checkEvery = checkEvery;
	}

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
		URI target = exchange.<Route>getRequiredAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR).getUri();
		if (!"lb".equals(target.getScheme())) {
			// A route with a fixed address leads outside the kit, where nobody may see our users' tokens
			return chain.filter(withHeaders(exchange, headers -> headers.remove(HttpHeaders.AUTHORIZATION)));
		}
		return exchange.getPrincipal().ofType(JwtAuthenticationToken.class)
				.map(caller -> caller.getToken().getTokenValue())
				.flatMap(clientsToken -> tokenFor(clientsToken, target.getHost())
						.map(token -> withHeaders(exchange, headers -> headers.setBearerAuth(token)))
						.doOnNext(changed -> forgetAfterSignOut(changed, clientsToken)))
				// Nobody is signed in, or it does not matter who, as when signing in
				.switchIfEmpty(Mono.fromSupplier(
						() -> withHeaders(exchange, headers -> headers.remove(HttpHeaders.AUTHORIZATION))))
				.flatMap(chain::filter);
	}

	/** Before the filters that send the request to a service. */
	@Override
	public int getOrder() {
		return 0;
	}

	private Mono<String> tokenFor(String clientsToken, String service) {
		return tokens.get(clientsToken, token -> new ConcurrentHashMap<>())
				.computeIfAbsent(service, name -> new ServiceToken(clientsToken, name)).current;
	}

	private static ServerWebExchange withHeaders(ServerWebExchange exchange, Consumer<HttpHeaders> change) {
		return exchange.mutate().request(request -> request.headers(change)).build();
	}

	/** Signing out works at once at this gateway. Other copies of it notice at their next check. */
	private void forgetAfterSignOut(ServerWebExchange exchange, String clientsToken) {
		if (exchange.getRequest().getPath().value().equals(SIGN_OUT)) {
			exchange.getResponse().beforeCommit(() -> Mono.fromRunnable(() -> tokens.invalidate(clientsToken)));
		}
	}

	/** One user's token for one service. */
	private class ServiceToken {

		private record Current(String token, Duration useFor) {
		}

		private final Mono<String> current;

		private volatile String lastToken;

		private volatile Instant lastTokenExpires = Instant.MIN;

		ServiceToken(String clientsToken, String service) {
			// Requests that arrive together share one question to the user service. A refusal is not remembered.
			this.current = request(clientsToken, service).map(this::keep)
					.onErrorResume(ServiceTokens::userServiceIsAway, this::carryOn)
					.cache(Current::useFor, refused -> Duration.ZERO, () -> Duration.ZERO).map(Current::token);
		}

		private Current keep(Answer answer) {
			Duration lifetime = Duration.ofSeconds(answer.seconds());
			lastToken = answer.token();
			lastTokenExpires = Instant.now().plus(lifetime);
			return new Current(answer.token(), shorter(lifetime, checkEvery));
		}

		/**
		 * Goes on with the last token until it expires, rather than stopping everyone. Asks again soon,
		 * because someone may have been suspended just before the user service went away.
		 */
		private Mono<Current> carryOn(Throwable ex) {
			Duration useFor = shorter(ASK_AGAIN_AFTER, checkEvery);
			if (Instant.now().plus(useFor).isBefore(lastTokenExpires)) {
				log.warn("The user service cannot be reached, so the gateway goes on with the last token: {}", ex.toString());
				return Mono.just(new Current(lastToken, useFor));
			}
			return Mono.error(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, null, ex));
		}

	}

	private static Duration shorter(Duration one, Duration other) {
		return one.compareTo(other) < 0 ? one : other;
	}

	private Mono<Answer> request(String clientsToken, String service) {
		return client.post()
				.body(BodyInserters.fromFormData("grant_type", "urn:ietf:params:oauth:grant-type:token-exchange")
						.with("client_id", thisService)
						.with("client_secret", secret)
						.with("subject_token", clientsToken)
						.with("subject_token_type", "urn:ietf:params:oauth:token-type:access_token")
						.with("audience", service))
				.retrieve().bodyToMono(Answer.class).timeout(TIMEOUT)
				.onErrorMap(WebClientResponseException.BadRequest.class,
						ex -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, null, ex));
	}

	private static boolean userServiceIsAway(Throwable ex) {
		return ex instanceof WebClientRequestException || ex instanceof TimeoutException
				|| ex instanceof WebClientResponseException;
	}

}
