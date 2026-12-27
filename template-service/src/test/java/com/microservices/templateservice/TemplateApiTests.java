package com.microservices.templateservice;

import com.microservices.test.FakeUserService;
import com.microservices.test.TestDatabase;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestDatabase.class, FakeUserService.Config.class })
class TemplateApiTests {

	@Autowired
	private RestTestClient client;

	@Autowired
	private FakeUserService userService;

	@Test
	void callsTheUserServiceOnBehalfOfTheCaller() {
		userService.respond("/user/me", 200, "{\"id\":7,\"name\":\"Amina\",\"username\":\"amina\"}");
		String token = userService.tokenFor(7, "amina", "USER");

		client.get().uri("/template/whoami").headers(headers -> headers.setBearerAuth(token)).exchange()
				.expectStatus().isOk().expectBody().jsonPath("$.username").isEqualTo("amina");
		assertThat(userService.authorizationReceivedAt("/user/me")).isEqualTo("Bearer " + token);
	}

	@Test
	void refusesRequestsWithoutAValidToken() {
		client.get().uri("/template/whoami").exchange().expectStatus().isUnauthorized();
		client.get().uri("/template/whoami").header("session-user", "{\"id\":7}").exchange().expectStatus()
				.isUnauthorized();
		client.get().uri("/template/whoami")
				.headers(headers -> headers.setBearerAuth(userService.tokenSignedWithAnotherKey())).exchange()
				.expectStatus().isUnauthorized();
	}

}
