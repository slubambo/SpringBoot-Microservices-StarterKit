package com.microservices.common.security;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * The user on whose behalf a request is made. To use it in a controller, add it as a
 * parameter: {@code List<Report> reports(Caller caller)}.
 */
public record Caller(Long id, Set<String> roles) {

	private static final String ROLE_PREFIX = "ROLE_";

	public boolean isAdmin() {
		return roles.contains("ADMIN");
	}

	/** Empty when the request has no token, and in code that runs outside a request. */
	public static Optional<Caller> current() {
		return SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token
				? Optional.of(new Caller(Long.valueOf(token.getToken().getSubject()), rolesOf(token)))
				: Optional.empty();
	}

	private static Set<String> rolesOf(JwtAuthenticationToken token) {
		return token.getAuthorities().stream()
				.map(GrantedAuthority::getAuthority)
				.filter(authority -> authority != null && authority.startsWith(ROLE_PREFIX))
				.map(authority -> authority.substring(ROLE_PREFIX.length()))
				.collect(Collectors.toUnmodifiableSet());
	}

}
