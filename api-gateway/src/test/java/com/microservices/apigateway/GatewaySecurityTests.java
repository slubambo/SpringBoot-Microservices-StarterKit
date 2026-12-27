package com.microservices.apigateway;

import com.microservices.test.FakeUserService;
import com.nimbusds.jwt.JWTClaimsSet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@Import({ FakeUserService.Config.class, GatewaySecurityTests.RouteToAFixedAddress.class })
class GatewaySecurityTests {

	/** Like a route to a program that is not one of our services. */
	@TestConfiguration(proxyBeanMethods = false)
	static class RouteToAFixedAddress {

		@Bean
		RouteLocator outside(RouteLocatorBuilder routes, FakeUserService server) {
			return routes.routes().route("outside", route -> route.path("/outside").uri(server.url())).build();
		}

	}

	@Autowired
	private WebTestClient client;

	@Autowired
	private FakeUserService userService;

	@BeforeEach
	void answers() {
		userService.forget("/token");
		userService.respond("/user/me", 200, "{\"username\":\"amina\"}");
		userService.respond("/auth/sign-in", 200, "{\"accessToken\":\"abc\"}");
	}

	@Test
	void aServiceGetsATokenForTheSameUserThatWorksNowhereElse() {
		callWith(userService.tokenFor(7, "amina", "USER")).expectStatus().isOk().expectBody().jsonPath("$.username")
				.isEqualTo("amina");

		JWTClaimsSet token = userService.tokenReceivedAt("/user/me");
		assertThat(token.getSubject()).isEqualTo("7");
		assertThat(token.getAudience()).as("where the token works").containsExactly("user-service");
	}

	@Test
	void anAddressOutsideTheKitGetsNoToken() {
		userService.respond("/outside", 200, "{}");

		client.get().uri("/outside").headers(headers -> headers.setBearerAuth(userService.tokenFor(7, "amina", "USER")))
				.exchange().expectStatus().isOk();

		assertThat(userService.authorizationReceivedAt("/outside")).isEmpty();
	}

	@Test
	void aTokenThatTheUserServiceNoLongerAcceptsIsRefused() {
		userService.respond("/token", 400, "{\"error\":\"invalid_grant\"}");

		problem(callWith(userService.tokenFor(7, "amina", "USER")), 401);
	}

	@Test
	void whenNoTokenCanBeMadeTheGatewaySaysTheServiceIsNotAvailable() {
		userService.respond("/token", 500, "{}");

		problem(callWith(userService.tokenFor(7, "amina", "USER")), 503);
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
		callWith(userService.tokenForAnotherService()).expectStatus().isUnauthorized();
	}

	@Test
	void signingInNeedsNoToken() {
		client.post().uri("/auth/sign-in").exchange().expectStatus().isOk();
	}

	/** Many clients also send a token after it has expired. */
	@ParameterizedTest
	@ValueSource(strings = { "sign-up", "sign-in", "forgot-password", "reset-password", "confirm-email", "resend-confirmation" })
	void anOldTokenDoesNotKeepAnyoneFromGettingBackIn(String action) {
		userService.respond("/auth/" + action, 200, "{}");

		client.post().uri("/auth/" + action).headers(headers -> headers.setBearerAuth("expired")).exchange()
				.expectStatus().isOk();
	}

	@Test
	void changingThePasswordNeedsAToken() {
		client.post().uri("/auth/change-password").headers(headers -> headers.setBearerAuth("expired")).exchange()
				.expectStatus().isUnauthorized();
	}

	@Test
	void aBrowserAppFromAnAllowedOriginMayCallTheGateway() {
		preflightFrom("http://localhost:5173").expectStatus().isOk().expectHeader()
				.valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173");
		preflightFrom("https://evil.example").expectStatus().isForbidden();
	}

	@Test
	void theGatewaysOwnErrorsAreProblemDetails() {
		String token = userService.tokenFor(7, "amina", "USER");

		problem(client.get().uri("/user/me").exchange(), 401);
		problem(callWith("not-a-token"), 401);
		problem(client.get().uri("/nowhere").headers(headers -> headers.setBearerAuth(token)).exchange(), 404);
		problem(client.get().uri("/template/notes").headers(headers -> headers.setBearerAuth(token)).exchange(), 503);
	}

	@Test
	void theDocsPageListsEveryServiceAndIsPublic() {
		userService.respond("/v3/api-docs", 200, "{\"openapi\":\"3.1.0\"}");

		client.get().uri("/v3/api-docs/swagger-config").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.urls[?(@.name == 'user-service')].url").isEqualTo("/docs/user-service")
				.jsonPath("$.urls[?(@.name == 'template-service')].url").isEqualTo("/docs/template-service");
		client.get().uri("/docs/user-service").exchange().expectStatus().isOk().expectBody().jsonPath("$.openapi")
				.isEqualTo("3.1.0");
	}

	private static void problem(WebTestClient.ResponseSpec response, int status) {
		response.expectStatus().isEqualTo(status).expectHeader()
				.contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON).expectBody().jsonPath("$.status")
				.isEqualTo(status);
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
