package com.microservices.apigateway;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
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
 */
@Component
class ServiceTokens implements GlobalFilter, Ordered {

	private static final Duration MARGIN = Duration.ofSeconds(10);

	private static final Duration TIMEOUT = Duration.ofSeconds(3);

	private record Key(String clientsToken, String service) {
	}

	private record Token(@JsonProperty("access_token") String value, @JsonProperty("expires_in") long seconds) {

		Duration timeToKeep() {
			Duration time = Duration.ofSeconds(seconds).minus(MARGIN);
			return time.isNegative() ? Duration.ZERO : time;
		}

	}

	/** Each entry asks for a token when it is first used, and again when that token is about to expire. */
	private final Cache<Key, Mono<Token>> tokens = Caffeine.newBuilder().maximumSize(100_000)
			.expireAfterAccess(Duration.ofMinutes(15)).build();

	private final WebClient client;

	private final String thisService;

	private final String secret;

	ServiceTokens(WebClient.Builder client, @Value("${app.security.token-uri}") String tokenUri,
			@Value("${spring.application.name}") String thisService,
			@Value("${app.security.service-secret}") String secret) {
		this.client = client.baseUrl(tokenUri).build();
		this.thisService = thisService;
		this.secret = secret;
	}

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
		URI target = exchange.<Route>getRequiredAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR).getUri();
		if (!"lb".equals(target.getScheme())) {
			// A route with a fixed address leads outside the kit, where nobody may see our users' tokens
			return chain.filter(withHeaders(exchange, headers -> headers.remove(HttpHeaders.AUTHORIZATION)));
		}
		return exchange.getPrincipal().ofType(JwtAuthenticationToken.class)
				.flatMap(caller -> tokenFor(caller.getToken().getTokenValue(), target.getHost()))
				.map(token -> withHeaders(exchange, headers -> headers.setBearerAuth(token)))
				.defaultIfEmpty(exchange) // A public path, called without a token
				.flatMap(chain::filter);
	}

	/** Before the filters that send the request to a service. */
	@Override
	public int getOrder() {
		return 0;
	}

	private static ServerWebExchange withHeaders(ServerWebExchange exchange, Consumer<HttpHeaders> change) {
		return exchange.mutate().request(request -> request.headers(change)).build();
	}

	private Mono<String> tokenFor(String clientsToken, String service) {
		return tokens.get(new Key(clientsToken, service),
				key -> request(key).cache(Token::timeToKeep, refused -> Duration.ZERO, () -> Duration.ZERO)).map(Token::value);
	}

	private Mono<Token> request(Key key) {
		return client.post()
				.body(BodyInserters.fromFormData("grant_type", "urn:ietf:params:oauth:grant-type:token-exchange")
						.with("client_id", thisService)
						.with("client_secret", secret)
						.with("subject_token", key.clientsToken())
						.with("subject_token_type", "urn:ietf:params:oauth:token-type:access_token")
						.with("audience", key.service()))
				.retrieve().bodyToMono(Token.class).timeout(TIMEOUT)
				// 400 means that the token is no longer good. Anything else is a problem of ours, not of the client.
				.onErrorMap(WebClientResponseException.BadRequest.class,
						ex -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, null, ex))
				.onErrorMap(ex -> ex instanceof WebClientRequestException || ex instanceof TimeoutException
						|| ex instanceof WebClientResponseException,
						ex -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, null, ex));
	}

}
