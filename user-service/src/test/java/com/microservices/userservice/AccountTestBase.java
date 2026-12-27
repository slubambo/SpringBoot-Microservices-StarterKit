package com.microservices.userservice;

import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.microservices.test.TestDatabase;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import static com.microservices.test.Requests.send;

/** What the tests of accounts have in common: signing up, signing in and getting tokens. */
@AutoConfigureRestTestClient
@Import(TestDatabase.class)
abstract class AccountTestBase {

	static final String PASSWORD = "correct-horse";

	@Autowired
	RestTestClient client;

	String newUser() {
		String username = "u" + UUID.randomUUID().toString().substring(0, 12);
		signUp(username, username + "@example.com").expectStatus().isCreated();
		return username;
	}

	ResponseSpec signUp(String username, String email) {
		return send(client, HttpMethod.POST, "/auth/sign-up", null,
				Map.of("name", "Test User", "username", username, "email", email, "password", PASSWORD));
	}

	ResponseSpec signOut(String token) {
		return send(client, HttpMethod.POST, "/auth/sign-out", token, null);
	}

	ResponseSpec signIn(String usernameOrEmail, String password) {
		return send(client, HttpMethod.POST, "/auth/sign-in", null,
				Map.of("usernameOrEmail", usernameOrEmail, "password", password));
	}

	/** A token that works at this service. The gateway gets one like this for every request it sends here. */
	String tokenOf(String username) {
		return exchanged(exchange(client, signedIn(username).accessToken(), "user-service"));
	}

	/** Asks for a token the way the gateway does. */
	static ResponseSpec exchange(RestTestClient client, String token, String service) {
		return exchange(client, "api-gateway", "api-gateway-dev-only", token, service);
	}

	static ResponseSpec exchange(RestTestClient client, String askingService, String secret, String token,
			String service) {
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("grant_type", "urn:ietf:params:oauth:grant-type:token-exchange");
		form.add("client_id", askingService);
		form.add("client_secret", secret);
		form.add("subject_token", token);
		form.add("audience", service);
		return client.post().uri("/token").contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).exchange();
	}

	record Exchanged(@JsonProperty("access_token") String value, @JsonProperty("expires_in") long seconds) {
	}

	Long idOf(String username) {
		return signedIn(username).currentUser().id();
	}

	SignedIn signedIn(String username) {
		return signIn(username, PASSWORD).expectBody(SignedIn.class).returnResult().getResponseBody();
	}

	ResponseSpec get(String uri, String token) {
		return send(client, HttpMethod.GET, uri, token, null);
	}

	static String exchanged(ResponseSpec response) {
		return response.expectStatus().isOk().expectBody(Exchanged.class).returnResult().getResponseBody().value();
	}

	static void refusal(ResponseSpec response, int status, String error) {
		response.expectStatus().isEqualTo(status).expectBody().jsonPath("$.error").isEqualTo(error)
				.jsonPath("$.access_token").doesNotExist();
	}

	static String body(ResponseSpec response) {
		return response.expectBody(String.class).returnResult().getResponseBody();
	}

	record SignedIn(String accessToken, CurrentUser currentUser) {
		record CurrentUser(Long id) {
		}
	}

}
