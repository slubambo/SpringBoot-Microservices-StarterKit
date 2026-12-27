package com.microservices.userservice;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.microservices.test.TestDatabase;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import static com.microservices.test.Requests.send;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = { "app.admin.username=boss",
		"app.admin.email=boss@example.com", "app.admin.password=" + AccountApiTests.PASSWORD })
@AutoConfigureRestTestClient
@Import(TestDatabase.class)
@ExtendWith(OutputCaptureExtension.class)
class AccountApiTests {

	static final String PASSWORD = "correct-horse";

	@Autowired
	private RestTestClient client;

	@Test
	void aNewUserCanSignUpAndThenSignIn() {
		String username = newUser();

		signIn(username, PASSWORD).expectStatus().isOk().expectBody()
				.jsonPath("$.accessToken").isNotEmpty()
				.jsonPath("$.tokenType").isEqualTo("Bearer")
				.jsonPath("$.expiresInSeconds").isEqualTo(3600)
				.jsonPath("$.currentUser.username").isEqualTo(username)
				.jsonPath("$.currentUser.roles[0]").isEqualTo("USER")
				.jsonPath("$.currentUser.password").doesNotExist();
	}

	@Test
	void usernamesAndEmailsIgnoreCase() {
		String username = newUser();

		signIn(username.toUpperCase(), PASSWORD).expectStatus().isOk();
		signIn(username.toUpperCase() + "@Example.com", PASSWORD).expectStatus().isOk();
		signUp(username.toUpperCase(), "other-" + username + "@example.com").expectStatus().isEqualTo(409);
	}

	@Test
	void aTakenUsernameOrEmailIsRejected() {
		String username = newUser();

		signUp(username, "other-" + username + "@example.com").expectStatus().isEqualTo(409);
		signUp("x" + username.substring(1), username + "@example.com").expectStatus().isEqualTo(409);
	}

	@Test
	void aTakenEmailIsNotWrittenToTheLog(CapturedOutput log) {
		String username = newUser();

		signUp("x" + username.substring(1), username + "@example.com").expectStatus().isEqualTo(409);

		assertThat(log).doesNotContain(username + "@example.com");
	}

	@Test
	void invalidDetailsAreRejected() {
		signUp("ab", "not-an-email").expectStatus().isBadRequest();
	}

	@Test
	void aPasswordThatIsTooLongToStoreIsRejected() {
		send(client, HttpMethod.POST, "/auth/sign-up", null, Map.of("name", "Test User", "username", "long-password",
				"email", "long-password@example.com", "password", "Ж".repeat(40))).expectStatus().isBadRequest();
	}

	@Test
	void aWrongPasswordAndAnUnknownUserLookTheSame() {
		String wrongPassword = body(signIn(newUser(), "wrong-password").expectStatus().isUnauthorized());
		String unknownUser = body(signIn("nobody", "wrong-password").expectStatus().isUnauthorized());

		assertThat(unknownUser).isEqualTo(wrongPassword);
	}

	@Test
	void aSuspendedUserCannotSignIn() {
		String username = newUser();
		send(client, HttpMethod.PUT, "/user/" + idOf(username) + "/status", tokenOf("boss"), Map.of("status", "SUSPENDED"))
				.expectStatus().isOk();

		signIn(username, PASSWORD).expectStatus().isForbidden();
		signIn(username, "wrong-password").expectStatus().isUnauthorized();
	}

	@Test
	void aRequestWithoutAValidTokenIsRefused() {
		client.get().uri("/user/me").exchange().expectStatus().isUnauthorized();
		client.get().uri("/user/me").header("session-user", "{\"id\":1}").exchange().expectStatus().isUnauthorized();
		get("/user/me", "not-a-token").expectStatus().isUnauthorized();
	}

	@Test
	void usersSeeTheirOwnDetailsButOnlyTheNameOfOthers() {
		String amina = newUser();
		String brian = newUser();

		get("/user/me", tokenOf(amina)).expectStatus().isOk().expectBody()
				.jsonPath("$.email").isEqualTo(amina + "@example.com");
		get("/user/" + idOf(brian), tokenOf(amina)).expectStatus().isOk().expectBody()
				.jsonPath("$.username").isEqualTo(brian)
				.jsonPath("$.email").doesNotExist();
		get("/user/999999", tokenOf(amina)).expectStatus().isNotFound();
	}

	@Test
	void onlyAdminsManageUsers() {
		String username = newUser();
		String rolesPath = "/user/" + idOf(username) + "/roles";
		Map<String, ?> admin = Map.of("roles", List.of("USER", "ADMIN"));

		get("/user", tokenOf(username)).expectStatus().isForbidden();
		send(client, HttpMethod.PUT, rolesPath, tokenOf(username), admin).expectStatus().isForbidden();
		send(client, HttpMethod.PUT, "/user/" + idOf(username) + "/status", tokenOf(username), Map.of("status", "CLOSED"))
				.expectStatus().isForbidden();

		get("/user?size=1", tokenOf("boss")).expectStatus().isOk().expectBody().jsonPath("$.content.length()").isEqualTo(1);
		send(client, HttpMethod.PUT, rolesPath, tokenOf("boss"), admin).expectStatus().isOk();
		get("/user", tokenOf(username)).expectStatus().isOk();
	}

	@Test
	void theTokenFromSigningInOnlyWorksAtTheGateway() {
		String token = signedIn(newUser()).accessToken();

		get("/user/me", token).expectStatus().isUnauthorized();
		exchange(client, token, "template-service").expectStatus().isOk();
	}

	@Test
	void aTokenForOneServiceIsOfNoUseAtAnother() {
		String user = newUser();
		String forTemplate = exchanged(exchange(client, signedIn(user).accessToken(), "template-service"));

		get("/user/me", forTemplate).expectStatus().isUnauthorized();
		// Whoever has a leaked token cannot exchange it either: not without a secret, and not as another service
		refusal(exchange(client, "template-service", "a-guess", forTemplate, "user-service"), 401, "invalid_client");
		refusal(exchange(client, "nobody", "", forTemplate, "user-service"), 401, "invalid_client");
		refusal(exchange(client, forTemplate, "user-service"), 400, "invalid_grant");
	}

	@Test
	void aServiceCanCallOnBehalfOfItsCallerButOnlyWhereItMay() {
		String user = newUser();
		String forTemplate = exchanged(exchange(client, signedIn(user).accessToken(), "template-service"));

		String forUserService = exchanged(
				exchange(client, "template-service", "template-service-dev-only", forTemplate, "user-service"));
		get("/user/me", forUserService).expectStatus().isOk().expectBody().jsonPath("$.username").isEqualTo(user);

		refusal(exchange(client, "template-service", "template-service-dev-only", forTemplate, "orders-service"), 400,
				"invalid_target");
	}

	@Test
	void onlyAValidTokenCanBeExchanged() {
		refusal(exchange(client, "not-a-token", "user-service"), 400, "invalid_grant");
	}

	@Test
	void signingOutEndsThatSignInOnly() {
		String user = newUser();
		String phone = signedIn(user).accessToken();
		String laptop = signedIn(user).accessToken();

		signOut(exchanged(exchange(client, phone, "user-service"))).expectStatus().isNoContent();

		refusal(exchange(client, phone, "user-service"), 400, "invalid_grant");
		exchange(client, laptop, "user-service").expectStatus().isOk();
	}

	@Test
	void signingOutNeedsAToken() {
		signOut(null).expectStatus().isUnauthorized();
	}

	@Test
	void aSuspendedUserLosesAccessAndHasToSignInAgainAfterwards() {
		String user = newUser();
		String token = signedIn(user).accessToken();
		String forTemplate = exchanged(exchange(client, token, "template-service"));
		String statusPath = "/user/" + idOf(user) + "/status";

		send(client, HttpMethod.PUT, statusPath, tokenOf("boss"), Map.of("status", "SUSPENDED")).expectStatus().isOk();
		refusal(exchange(client, token, "user-service"), 400, "invalid_grant");
		refusal(exchange(client, "template-service", "template-service-dev-only", forTemplate, "user-service"), 400,
				"invalid_grant");

		send(client, HttpMethod.PUT, statusPath, tokenOf("boss"), Map.of("status", "ACTIVE")).expectStatus().isOk();
		refusal(exchange(client, token, "user-service"), 400, "invalid_grant");
		signIn(user, PASSWORD).expectStatus().isOk();
	}

	@Test
	void newRolesApplyToSomeoneWhoIsAlreadySignedIn() {
		String user = newUser();
		String token = signedIn(user).accessToken();
		String rolesPath = "/user/" + idOf(user) + "/roles";
		get("/user", exchanged(exchange(client, token, "user-service"))).expectStatus().isForbidden();

		send(client, HttpMethod.PUT, rolesPath, tokenOf("boss"), Map.of("roles", List.of("USER", "ADMIN"))).expectStatus().isOk();
		get("/user", exchanged(exchange(client, token, "user-service"))).expectStatus().isOk();

		send(client, HttpMethod.PUT, rolesPath, tokenOf("boss"), Map.of("roles", List.of("USER"))).expectStatus().isOk();
		get("/user", exchanged(exchange(client, token, "user-service"))).expectStatus().isForbidden();
	}

	@Test
	void onlyThePublicKeyIsPublished() {
		client.get().uri("/.well-known/jwks.json").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.keys[0].kty").isEqualTo("RSA")
				.jsonPath("$.keys[0].d").doesNotExist();
	}

	private String newUser() {
		String username = "u" + UUID.randomUUID().toString().substring(0, 12);
		signUp(username, username + "@example.com").expectStatus().isCreated();
		return username;
	}

	private ResponseSpec signUp(String username, String email) {
		return send(client, HttpMethod.POST, "/auth/sign-up", null,
				Map.of("name", "Test User", "username", username, "email", email, "password", PASSWORD));
	}

	private ResponseSpec signOut(String token) {
		return send(client, HttpMethod.POST, "/auth/sign-out", token, null);
	}

	private ResponseSpec signIn(String usernameOrEmail, String password) {
		return send(client, HttpMethod.POST, "/auth/sign-in", null,
				Map.of("usernameOrEmail", usernameOrEmail, "password", password));
	}

	/** A token that works at this service. The gateway gets one like this for every request it sends here. */
	private String tokenOf(String username) {
		return exchanged(exchange(client, signedIn(username).accessToken(), "user-service"));
	}

	/** Asks for a token the way the gateway does. */
	private static ResponseSpec exchange(RestTestClient client, String token, String service) {
		return exchange(client, "api-gateway", "api-gateway-dev-only", token, service);
	}

	private static ResponseSpec exchange(RestTestClient client, String askingService, String secret, String token,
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

	private Long idOf(String username) {
		return signedIn(username).currentUser().id();
	}

	private SignedIn signedIn(String username) {
		return signIn(username, PASSWORD).expectBody(SignedIn.class).returnResult().getResponseBody();
	}

	private ResponseSpec get(String uri, String token) {
		return send(client, HttpMethod.GET, uri, token, null);
	}

	private static String exchanged(ResponseSpec response) {
		return response.expectStatus().isOk().expectBody(Exchanged.class).returnResult().getResponseBody().value();
	}

	private static void refusal(ResponseSpec response, int status, String error) {
		response.expectStatus().isEqualTo(status).expectBody().jsonPath("$.error").isEqualTo(error)
				.jsonPath("$.access_token").doesNotExist();
	}

	private static String body(ResponseSpec response) {
		return response.expectBody(String.class).returnResult().getResponseBody();
	}

	record SignedIn(String accessToken, CurrentUser currentUser) {
		record CurrentUser(Long id) {
		}
	}

}
