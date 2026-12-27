package com.microservices.apigateway;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import reactor.core.publisher.Mono;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.web.server.authentication.ServerBearerTokenAuthenticationConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import org.springframework.web.server.ServerWebExchange;

/** Refuses requests without a valid token before they reach a service. Services check the token again. */
@Configuration(proxyBeanMethods = false)
class GatewaySecurityConfiguration {

	/** What people do who are not signed in. */
	private static final Set<String> WITHOUT_TOKEN = Set.of("/auth/sign-up", "/auth/sign-in", "/auth/forgot-password",
			"/auth/reset-password", "/auth/confirm-email", "/auth/resend-confirmation");

	private static final ServerBearerTokenAuthenticationConverter HEADER = new ServerBearerTokenAuthenticationConverter();

	@Bean
	SecurityWebFilterChain securityFilterChain(ServerHttpSecurity http, GatewayErrors errors,
			@Value("${app.security.public-paths}") String[] publicPaths) {
		return http
				// Tokens are sent in a header, not a cookie, so there is no session to protect from CSRF
				.csrf(ServerHttpSecurity.CsrfSpec::disable)
				.cors(Customizer.withDefaults())
				.authorizeExchange(exchanges -> exchanges
						.pathMatchers(publicPaths).permitAll()
						.anyExchange().authenticated())
				.oauth2ResourceServer(server -> server.jwt(Customizer.withDefaults())
						.bearerTokenConverter(GatewaySecurityConfiguration::tokenOf).authenticationEntryPoint(errors))
				.exceptionHandling(handling -> handling.authenticationEntryPoint(errors))
				.build();
	}

	/**
	 * Many clients send the token they have with every request, also after it has stopped working.
	 * That must not keep anyone from signing in or choosing a new password, so it is ignored there.
	 */
	private static Mono<Authentication> tokenOf(ServerWebExchange exchange) {
		String path = exchange.getRequest().getPath().value();
		return WITHOUT_TOKEN.contains(path) ? Mono.empty() : HEADER.convert(exchange);
	}

	/** Decides which web apps may call the kit from a browser. Services need no CORS settings of their own. */
	@Bean
	CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.allowed-origins}") List<String> allowedOrigins) {
		CorsConfiguration cors = new CorsConfiguration();
		cors.setAllowedOriginPatterns(allowedOrigins);
		cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
		cors.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE));
		cors.setExposedHeaders(List.of(HttpHeaders.LOCATION));
		cors.setMaxAge(Duration.ofHours(1));
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", cors);
		return source;
	}

}
