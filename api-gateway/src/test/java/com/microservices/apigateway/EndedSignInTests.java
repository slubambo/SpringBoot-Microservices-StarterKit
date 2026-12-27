package com.microservices.apigateway;

import java.time.Duration;

import com.microservices.test.FakeUserService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.test.web.reactive.server.WebTestClient.ResponseSpec;

/** What happens to someone who is signed in when that ends, or when the user service goes away. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@Import(FakeUserService.Config.class)
class EndedSignInTests {

	private static final Duration CHECK_EVERY = Duration.ofMillis(200);

	@Autowired
	private WebTestClient client;

	@Autowired
	private FakeUserService userService;

	private String token;

	@BeforeEach
	void aSignedInUser() {
		userService.forget("/token");
		userService.respond("/user/me", 200, "{}");
		userService.respond("/auth/sign-out", 204, "");
		// A sign-in of its own for each test
		token = userService.tokenFor(System.nanoTime(), "amina", "USER");
		me().expectStatus().isOk();
	}

	@Test
	void afterSigningOutTheTokenStopsWorkingAtOnce() {
		theUserServiceRefuses();
		me().expectStatus().isOk(); // Not checked again yet

		client.post().uri("/auth/sign-out").headers(headers -> headers.setBearerAuth(token)).exchange().expectStatus()
				.isNoContent();

		me().expectStatus().isUnauthorized();
	}

	@Nested
	@TestPropertySource(properties = "app.security.check-sign-in-every=200ms")
	class AtTheNextCheck {

		@Test
		void aUserWhoWasSuspendedIsRefused() throws InterruptedException {
			theUserServiceRefuses();
			Thread.sleep(CHECK_EVERY.multipliedBy(2));

			me().expectStatus().isUnauthorized();
			me().expectStatus().isUnauthorized();
		}

		@Test
		void everyoneCanGoOnWhileTheUserServiceIsAway() throws InterruptedException {
			userService.respond("/token", 503, "{}");
			Thread.sleep(CHECK_EVERY.multipliedBy(2));

			me().expectStatus().isOk();

			theUserServiceRefuses();
			Thread.sleep(CHECK_EVERY.multipliedBy(2));
			me().expectStatus().isUnauthorized();
		}

	}

	private void theUserServiceRefuses() {
		userService.respond("/token", 400, "{\"error\":\"invalid_grant\"}");
	}

	private ResponseSpec me() {
		return client.get().uri("/user/me").headers(headers -> headers.setBearerAuth(token)).exchange();
	}

}
