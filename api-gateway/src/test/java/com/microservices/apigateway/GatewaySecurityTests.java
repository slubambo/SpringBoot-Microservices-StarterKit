package com.microservices.apigateway;

import com.microservices.test.FakeUserService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@Import(FakeUserService.Config.class)
class GatewaySecurityTests {

	@Autowired
	private WebTestClient client;

	@Autowired
	private FakeUserService userService;

	@BeforeEach
	void answers() {
		userService.respond("/user/me", 200, "{\"username\":\"amina\"}");
		userService.respond("/auth/sign-in", 200, "{\"accessToken\":\"abc\"}");
	}

	@Test
	void aSignedInUserReachesTheServiceWithTheirToken() {
		String token = userService.tokenFor(7, "amina", "USER");

		callWith(token).expectStatus().isOk().expectBody().jsonPath("$.username").isEqualTo("amina");
		assertThat(userService.authorizationReceivedAt("/user/me")).isEqualTo("Bearer " + token);
	}

	@Test
	void aRequestWithoutATokenIsRefused() {
		client.get().uri("/user/me").exchange().expectStatus().isUnauthorized();
	}

	@Test
	void aTokenThatCannotBeTrustedIsRefused() {
		callWith("not-a-token").expectStatus().isUnauthorized();
		callWith(userService.expiredToken()).expectStatus().isUnauthorized();
		callWith(userService.tokenFromAnotherIssuer()).expectStatus().isUnauthorized();
		callWith(userService.tokenSignedWithAnotherKey()).expectStatus().isUnauthorized();
	}

	@Test
	void signingInNeedsNoToken() {
		client.post().uri("/auth/sign-in").exchange().expectStatus().isOk();
	}

	@Test
	void aBrowserAppFromAnAllowedOriginMayCallTheGateway() {
		preflightFrom("http://localhost:5173").expectStatus().isOk().expectHeader()
				.valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173");
		preflightFrom("https://evil.example").expectStatus().isForbidden();
	}

	private WebTestClient.ResponseSpec callWith(String token) {
		return client.get().uri("/user/me").headers(headers -> headers.setBearerAuth(token)).exchange();
	}

	private WebTestClient.ResponseSpec preflightFrom(String origin) {
		return client.options().uri("/user/me").header(HttpHeaders.ORIGIN, origin)
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization").exchange();
	}

}
