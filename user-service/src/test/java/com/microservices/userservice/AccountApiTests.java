package com.microservices.userservice;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestDatabase.class)
class AccountApiTests {

	private static final String PASSWORD = "correct-horse";

	@Autowired
	private RestTestClient client;

	@Test
	void aNewUserCanSignUpAndThenSignIn() {
		String username = uniqueUsername();
		signUp(username, username + "@example.com").expectStatus().isCreated();

		signIn(username, PASSWORD).expectStatus().isOk().expectBody()
				.jsonPath("$.accessToken").isNotEmpty()
				.jsonPath("$.currentUser.username").isEqualTo(username)
				.jsonPath("$.currentUser.status").isEqualTo("ACTIVE");
	}

	@Test
	void usernamesAndEmailsIgnoreCase() {
		String username = uniqueUsername();
		signUp(username, username + "@example.com").expectStatus().isCreated();

		signIn(username.toUpperCase(), PASSWORD).expectStatus().isOk();
		signIn(username.toUpperCase() + "@Example.com", PASSWORD).expectStatus().isOk();
		signUp(username.toUpperCase(), "other-" + username + "@example.com").expectStatus().is4xxClientError();
	}

	@Test
	void aTakenUsernameOrEmailIsRejected() {
		String username = uniqueUsername();
		signUp(username, username + "@example.com").expectStatus().isCreated();

		signUp(username, "other-" + username + "@example.com").expectStatus().is4xxClientError();
		signUp("x" + username.substring(1), username + "@example.com").expectStatus().is4xxClientError();
	}

	@Test
	void invalidDetailsAreRejected() {
		signUp("ab", "not-an-email").expectStatus().isBadRequest();
	}

	private RestTestClient.ResponseSpec signUp(String username, String email) {
		return post("/auth/sign-up",
				Map.of("name", "Test User", "username", username, "email", email, "password", PASSWORD));
	}

	private RestTestClient.ResponseSpec signIn(String usernameOrEmail, String password) {
		return post("/auth/sign-in", Map.of("usernameOrEmail", usernameOrEmail, "password", password));
	}

	private RestTestClient.ResponseSpec post(String uri, Object body) {
		return client.post().uri(uri).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	private static String uniqueUsername() {
		return "u" + UUID.randomUUID().toString().substring(0, 12);
	}

}
