package com.microservices.common.security;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import feign.RequestInterceptor;

/** Sends the caller's token along on Feign calls, so the next service knows who is asking. */
@AutoConfiguration
@ConditionalOnClass(RequestInterceptor.class)
public class FeignTokenRelayAutoConfiguration {

	@Bean
	RequestInterceptor tokenRelay() {
		return request -> {
			if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken caller) {
				request.header(HttpHeaders.AUTHORIZATION, "Bearer " + caller.getToken().getTokenValue());
			}
		};
	}

}
