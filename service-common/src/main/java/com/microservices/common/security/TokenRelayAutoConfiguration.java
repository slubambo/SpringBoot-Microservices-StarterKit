package com.microservices.common.security;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.http.client.autoconfigure.HttpClientProperties;
import org.springframework.boot.http.client.autoconfigure.service.HttpServiceClientProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.support.RestClientHttpServiceGroupConfigurer;

/**
 * Sends the caller's token along when a service calls another one through an
 * {@code @HttpExchange} interface, so the next service knows who is asking.
 */
@AutoConfiguration(
		afterName = "org.springframework.boot.http.client.autoconfigure.service.HttpServiceClientPropertiesAutoConfiguration")
@ConditionalOnClass({ RestClientHttpServiceGroupConfigurer.class, HttpServiceClientProperties.class })
public class TokenRelayAutoConfiguration {

	@Bean
	@ConditionalOnBean(HttpServiceClientProperties.class)
	RestClientHttpServiceGroupConfigurer tokenRelay(HttpServiceClientProperties clients) {
		return groups -> groups.filter(group -> isOneOfOurServices(clients.get(group.name())))
				.forEachClient((group, client) -> client.requestInterceptor(sendTokenAlong()));
	}

	/**
	 * Our own services are found through the naming server, so they have no fixed address. A
	 * client with one, such as a payment provider's API, must not see our users' tokens.
	 */
	private static boolean isOneOfOurServices(HttpClientProperties client) {
		String address = client == null ? null : client.getBaseUrl();
		return address == null || address.startsWith("lb:");
	}

	private static ClientHttpRequestInterceptor sendTokenAlong() {
		return (request, body, next) -> {
			if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken caller) {
				request.getHeaders().setBearerAuth(caller.getToken().getTokenValue());
			}
			return next.execute(request, body);
		};
	}

}
