package com.microservices.common.security;

import java.net.URI;

import com.github.benmanes.caffeine.cache.Caffeine;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.client.autoconfigure.HttpClientProperties;
import org.springframework.boot.http.client.autoconfigure.service.HttpServiceClientProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientHttpServiceGroupConfigurer;

/**
 * When a service calls another one through an {@code @HttpExchange} interface, sends a token
 * along for the same caller, so the next service knows who is asking.
 */
@AutoConfiguration(afterName = {
		"org.springframework.boot.http.client.autoconfigure.service.HttpServiceClientPropertiesAutoConfiguration",
		"org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration" })
@ConditionalOnClass({ RestClientHttpServiceGroupConfigurer.class, HttpServiceClientProperties.class, Caffeine.class })
@EnableConfigurationProperties(ServiceSecurityProperties.class)
public class TokenRelayAutoConfiguration {

	@Bean
	@ConditionalOnBean({ HttpServiceClientProperties.class, RestClient.Builder.class })
	RestClientHttpServiceGroupConfigurer tokenRelay(HttpServiceClientProperties clients, RestClient.Builder client,
			ServiceSecurityProperties properties, @Value("${spring.application.name}") String thisService) {
		ServiceTokens tokens = new ServiceTokens(client, thisService, properties);
		return groups -> groups.filter(group -> isOneOfOurServices(clients.get(group.name())))
				.forEachClient((group, builder) -> builder
						.requestInterceptor(sendTokenAlong(tokens, serviceName(group.name(), clients.get(group.name())))));
	}

	/**
	 * Our own services are found through the naming server, so they have no fixed address. A
	 * client with one, such as a payment provider's API, must not see our users' tokens.
	 */
	private static boolean isOneOfOurServices(HttpClientProperties client) {
		String address = addressOf(client);
		return address == null || address.startsWith("lb:");
	}

	private static String serviceName(String group, HttpClientProperties client) {
		String address = addressOf(client);
		return address == null ? group : URI.create(address).getHost();
	}

	private static String addressOf(HttpClientProperties client) {
		return client == null ? null : client.getBaseUrl();
	}

	private static ClientHttpRequestInterceptor sendTokenAlong(ServiceTokens tokens, String service) {
		return (request, body, next) -> {
			if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken caller) {
				request.getHeaders().setBearerAuth(tokens.exchange(caller.getToken().getTokenValue(), service));
			}
			return next.execute(request, body);
		};
	}

}
