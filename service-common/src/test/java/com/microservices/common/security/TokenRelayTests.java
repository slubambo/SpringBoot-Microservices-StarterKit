package com.microservices.common.security;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.client.autoconfigure.service.HttpServiceClientPropertiesAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.service.HttpServiceClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.service.annotation.PostExchange;
import org.springframework.web.service.registry.ImportHttpServices;

import static org.assertj.core.api.Assertions.assertThat;

class TokenRelayTests {

	interface PaymentProvider {

		@PostExchange("/payments")
		void pay();

	}

	private final List<String> tokensReceived = new CopyOnWriteArrayList<>();

	private HttpServer outsideTheKit;

	@BeforeEach
	void start() throws IOException {
		outsideTheKit = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		outsideTheKit.createContext("/", exchange -> {
			tokensReceived.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
			exchange.sendResponseHeaders(204, -1);
			exchange.close();
		});
		outsideTheKit.start();
		SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(
				Jwt.withTokenValue("the-callers-token").header("alg", "RS256").subject("7").build()));
	}

	@AfterEach
	void stop() {
		SecurityContextHolder.clearContext();
		outsideTheKit.stop(0);
	}

	/** That our own services do get the token is tested in template-service. */
	@Test
	void anAddressOutsideTheKitNeverGetsTheCallersToken() {
		new ApplicationContextRunner().withUserConfiguration(Clients.class)
				.withPropertyValues("spring.application.name=orders-service", "app.security.service-secret=secret",
						"app.security.token-uri=http://localhost:1/token", "spring.http.serviceclient.payment-provider.base-url=http://localhost:"
						+ outsideTheKit.getAddress().getPort())
				.run(service -> service.getBean(PaymentProvider.class).pay());

		assertThat(tokensReceived).containsExactly("null");
	}

	@Configuration(proxyBeanMethods = false)
	@ImportHttpServices(group = "payment-provider", types = PaymentProvider.class)
	@ImportAutoConfiguration({ HttpServiceClientPropertiesAutoConfiguration.class, HttpServiceClientAutoConfiguration.class,
			RestClientAutoConfiguration.class, TokenRelayAutoConfiguration.class })
	static class Clients {
	}

}
