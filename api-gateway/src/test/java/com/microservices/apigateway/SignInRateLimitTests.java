package com.microservices.apigateway;

import java.time.Duration;

import com.microservices.test.FakeUserService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.client.ReactorResourceFactory;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.GenericContainer;


@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
		"app.sign-in-limit.attempts-per-minute=3", "server.forward-headers-strategy=framework" })
@AutoConfigureWebTestClient
@ActiveProfiles("rate-limit")
@Import({ FakeUserService.Config.class, SignInRateLimitTests.Valkey.class })
class SignInRateLimitTests {

	@TestConfiguration(proxyBeanMethods = false)
	static class Valkey {

		@Bean
		@ServiceConnection(name = "redis")
		GenericContainer<?> valkey() {
			return new GenericContainer<>("valkey/valkey:9-alpine").withExposedPorts(6379);
		}

	}

	/** Without this, closing the second gateway would also stop the network threads of the first. */
	@TestConfiguration(proxyBeanMethods = false)
	static class OwnNetworkThreads {

		@Bean
		ReactorResourceFactory reactorResourceFactory() {
			ReactorResourceFactory factory = new ReactorResourceFactory();
			factory.setUseGlobalResources(false);
			factory.setShutdownQuietPeriod(Duration.ZERO);
			return factory;
		}

	}

	@Autowired
	private WebTestClient client;

	@Autowired
	private FakeUserService userService;

	@Autowired
	private GenericContainer<?> valkey;

	@Test
	void repeatedAttemptsAreStoppedOnEveryCopyOfTheGateway() {
		userService.respond("/auth/sign-in", 200, "{}");
		userService.respond("/user/me", 200, "{}");

		for (int attempt = 1; attempt <= 3; attempt++) {
			signIn(client).expectStatus().isOk();
		}
		signIn(client).expectStatus().isEqualTo(429).expectHeader()
				.contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);

		try (ConfigurableApplicationContext secondGateway = startAnotherGateway()) {
			String port = secondGateway.getEnvironment().getProperty("local.server.port");
			signIn(WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build()).expectStatus()
					.isEqualTo(429);
		}

		String token = userService.tokenFor(7, "amina", "USER");
		client.get().uri("/user/me").headers(headers -> headers.setBearerAuth(token)).exchange().expectStatus().isOk();
	}

	@Test
	void clientsBehindAProxyAreCountedSeparately() {
		userService.respond("/auth/sign-in", 200, "{}");

		for (int attempt = 1; attempt <= 3; attempt++) {
			signInThroughProxy("203.0.113.5").expectStatus().isOk();
		}
		signInThroughProxy("203.0.113.5").expectStatus().isEqualTo(429);
		signInThroughProxy("203.0.113.6").expectStatus().isOk();
	}

	private WebTestClient.ResponseSpec signInThroughProxy(String clientAddress) {
		return client.post().uri("/auth/sign-in").header("X-Forwarded-For", clientAddress).exchange();
	}

	private ConfigurableApplicationContext startAnotherGateway() {
		return new SpringApplicationBuilder(ApiGatewayApplication.class, OwnNetworkThreads.class).profiles("rate-limit").run(
				"--server.port=0", "--app.sign-in-limit.attempts-per-minute=3",
				"--spring.data.redis.host=" + valkey.getHost(),
				"--spring.data.redis.port=" + valkey.getFirstMappedPort());
	}

	private static WebTestClient.ResponseSpec signIn(WebTestClient gateway) {
		return gateway.post().uri("/auth/sign-in").exchange();
	}

}
