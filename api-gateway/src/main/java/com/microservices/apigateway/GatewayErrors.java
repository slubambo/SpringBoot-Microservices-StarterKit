package com.microservices.apigateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponse;
import org.springframework.web.server.ServerWebExchange;

/** Answers the gateway's own errors in the same Problem Details format that the services use. */
@Component
@Order(-2) // Before Spring Boot's own handler
class GatewayErrors implements ErrorWebExceptionHandler, ServerAuthenticationEntryPoint {

	private static final Logger log = LoggerFactory.getLogger(GatewayErrors.class);

	private final JsonMapper json;

	GatewayErrors(JsonMapper json) {
		this.json = json;
	}

	/** The token is missing or not valid. */
	@Override
	public Mono<Void> commence(ServerWebExchange exchange, AuthenticationException ex) {
		exchange.getResponse().getHeaders().set(HttpHeaders.WWW_AUTHENTICATE,
				ex instanceof OAuth2AuthenticationException ? "Bearer error=\"invalid_token\"" : "Bearer");
		return write(exchange.getResponse(), HttpStatus.UNAUTHORIZED, "Sign in and send a valid token.");
	}

	/** No service answers this path, or the service cannot be reached. */
	@Override
	public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
		if (exchange.getResponse().isCommitted()) {
			return Mono.error(ex);
		}
		HttpStatusCode status = ex instanceof ErrorResponse known ? known.getStatusCode()
				: ex instanceof java.net.ConnectException ? HttpStatus.SERVICE_UNAVAILABLE
				: HttpStatus.INTERNAL_SERVER_ERROR;
		if (status.is5xxServerError()) {
			log.error("{} {} failed", exchange.getRequest().getMethod(), exchange.getRequest().getPath(), ex);
		}
		return write(exchange.getResponse(), status, switch (status.value()) {
			case 401 -> "Sign in and send a valid token.";
			case 404 -> "Nothing answers this path.";
			case 429 -> "Too many attempts. Wait a minute and try again.";
			case 503 -> "This service is not available right now. Try again in a moment.";
			default -> "The request could not be handled.";
		});
	}

	private Mono<Void> write(ServerHttpResponse response, HttpStatusCode status, String detail) {
		response.setStatusCode(status);
		response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
		byte[] body = json.writeValueAsBytes(ProblemDetail.forStatusAndDetail(status, detail));
		return response.writeWith(Mono.just(response.bufferFactory().wrap(body)));
	}

}
