package com.microservices.userservice;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;

import static com.microservices.test.Requests.send;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;

/** Signing in needs a confirmed address here. In the other tests, it does not. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = { "app.email.confirmation-required=true",
		"app.admin.username=boss", "app.admin.email=boss@example.com", "app.admin.password=" + AccountTestBase.PASSWORD })
class PasswordAndEmailTests extends AccountTestBase {

	private static final String NEW_PASSWORD = "battery-staple";

	@Autowired
	private JdbcClient database;

	@MockitoBean
	private JavaMailSender mail;

	@Test
	void aNewUserConfirmsTheirAddressBeforeSigningIn() {
		String user = newUser();
		signIn(user, PASSWORD).expectStatus().isForbidden();
		signIn(user, "wrong-password").expectStatus().isUnauthorized();
		String token = tokenSentTo(user, "confirm-email");

		confirm(token).expectStatus().isNoContent();

		signIn(user, PASSWORD).expectStatus().isOk().expectBody().jsonPath("$.currentUser.emailConfirmed").isEqualTo(true);
		confirm(token).expectStatus().isBadRequest();
	}

	@Test
	void theFirstAdministratorNeedsNoConfirmation() {
		signIn("boss", PASSWORD).expectStatus().isOk();
	}

	@Test
	void theConfirmationCanBeSentAgain() {
		String user = newUser();
		String first = tokenSentTo(user, "confirm-email");
		aMinuteLater(user);

		ask("resend-confirmation", user + "@example.com");
		await().untilAsserted(() -> assertThat(emailsTo(user)).hasSize(2));

		confirm(first).expectStatus().isBadRequest();
		confirm(tokenSentTo(user, "confirm-email")).expectStatus().isNoContent();
	}

	@Test
	void aForgottenPasswordCanBeReplacedOnce() {
		String user = confirmedUser();
		String phone = signedIn(user).accessToken();

		ask("forgot-password", user.toUpperCase() + "@Example.com");
		String token = tokenSentTo(user, "reset-password");
		reset(token, "short").expectStatus().isBadRequest();
		reset(token, "Ж".repeat(40)).expectStatus().isBadRequest(); // Too long to store, and the link still works
		reset(token, NEW_PASSWORD).expectStatus().isNoContent();

		signIn(user, PASSWORD).expectStatus().isUnauthorized();
		signIn(user, NEW_PASSWORD).expectStatus().isOk();
		refusal(exchange(client, phone, "user-service"), 400, "invalid_grant");
		reset(token, "another-password").expectStatus().isBadRequest();
	}

	@Test
	void choosingAPasswordAlsoConfirmsTheAddress() {
		String user = newUser();

		ask("forgot-password", user + "@example.com");
		reset(tokenSentTo(user, "reset-password"), NEW_PASSWORD).expectStatus().isNoContent();

		signIn(user, NEW_PASSWORD).expectStatus().isOk();
	}

	@Test
	void theAnswerDoesNotShowWhetherAnAccountExists() {
		String user = confirmedUser();

		for (String action : List.of("forgot-password", "resend-confirmation")) {
			assertThat(body(ask(action, "nobody@example.com"))).isEqualTo(body(ask(action, user + "@example.com")));
		}
		tokenSentTo(user, "reset-password");
		await().during(Duration.ofMillis(500)).untilAsserted(() -> assertThat(emailsTo("nobody")).isEmpty());
		assertThat(emailsTo(user)).hasSize(2); // The first was sent when signing up
	}

	@Test
	void aMailboxCannotBeFilled() {
		String user = newUser();
		String address = user + "@example.com";

		ask("forgot-password", address);
		String token = tokenSentTo(user, "reset-password");
		ask("forgot-password", address);
		ask("resend-confirmation", address);

		await().during(Duration.ofMillis(500)).untilAsserted(() -> assertThat(emailsTo(user)).hasSize(2));
		reset(token, NEW_PASSWORD).expectStatus().isNoContent();
	}

	@Test
	void afterAnEmailThatCouldNotBeSentTheUserCanAskAgainAtOnce() {
		String user = confirmedUser();
		willThrow(new MailSendException("away")).willDoNothing().given(mail).send(any(SimpleMailMessage.class));

		ask("forgot-password", user + "@example.com");
		await().untilAsserted(() -> assertThat(emailsTo(user)).hasSize(2));
		await().until(() -> database.sql("select count(*) from email_links where user_id = (select id from users where username = ?)")
				.param(user).query(Long.class).single() == 0);
		ask("forgot-password", user + "@example.com");

		await().untilAsserted(() -> assertThat(emailsTo(user)).hasSize(3));
		reset(tokenSentTo(user, "reset-password"), NEW_PASSWORD).expectStatus().isNoContent();
	}

	@Test
	void aSuspendedUserGetsNoLink() {
		String user = confirmedUser();
		database.sql("update users set status = 'SUSPENDED' where username = ?").param(user).update();

		ask("forgot-password", user + "@example.com");

		await().during(Duration.ofMillis(500)).untilAsserted(() -> assertThat(emailsTo(user)).hasSize(1));
	}

	@Test
	void anExpiredLinkIsRefused() {
		String user = newUser();
		String token = tokenSentTo(user, "confirm-email");
		database.sql("update email_links set expires_at = now() where user_id = (select id from users where username = ?)")
				.param(user).update();

		confirm(token).expectStatus().isBadRequest();
	}

	@Test
	void aLinkOnlyWorksForWhatItIsMeantFor() {
		String user = newUser();
		String token = tokenSentTo(user, "confirm-email");

		reset(token, NEW_PASSWORD).expectStatus().isBadRequest();
		confirm("made-up").expectStatus().isBadRequest();
		confirm(token).expectStatus().isNoContent();
	}

	@Test
	void onlyAHashOfTheLinkIsStored() {
		String user = newUser();
		String token = tokenSentTo(user, "confirm-email");

		assertThat(database.sql("select token_hash from email_links").query(String.class).list()).isNotEmpty()
				.doesNotContain(token);
	}

	@Test
	void changingThePasswordNeedsTheOldOneAndEndsOtherSignIns() {
		String user = confirmedUser();
		String phone = signedIn(user).accessToken();
		String laptop = signedIn(user).accessToken();
		ask("forgot-password", user + "@example.com");
		String oldLink = tokenSentTo(user, "reset-password");

		change(null, PASSWORD).expectStatus().isUnauthorized();
		change(laptop, "wrong-password").expectStatus().isBadRequest();
		change(laptop, PASSWORD).expectStatus().isNoContent();

		refusal(exchange(client, phone, "user-service"), 400, "invalid_grant");
		exchange(client, laptop, "user-service").expectStatus().isOk();
		signIn(user, PASSWORD).expectStatus().isUnauthorized();
		signIn(user, NEW_PASSWORD).expectStatus().isOk();
		reset(oldLink, "another-password").expectStatus().isBadRequest();
	}

	private String confirmedUser() {
		String user = newUser();
		confirm(tokenSentTo(user, "confirm-email")).expectStatus().isNoContent();
		return user;
	}

	private ResponseSpec confirm(String token) {
		return send(client, HttpMethod.POST, "/auth/confirm-email", null, Map.of("token", token));
	}

	private ResponseSpec ask(String action, String email) {
		return send(client, HttpMethod.POST, "/auth/" + action, null, Map.of("email", email)).expectStatus().isAccepted();
	}

	private ResponseSpec reset(String token, String newPassword) {
		return send(client, HttpMethod.POST, "/auth/reset-password", null, Map.of("token", token, "newPassword", newPassword));
	}

	private ResponseSpec change(String signedIn, String currentPassword) {
		String token = signedIn == null ? null : exchanged(exchange(client, signedIn, "user-service"));
		return send(client, HttpMethod.POST, "/auth/change-password", token,
				Map.of("currentPassword", currentPassword, "newPassword", NEW_PASSWORD));
	}

	/** Waits for the email, and takes the token out of the last link to that page. */
	private String tokenSentTo(String username, String page) {
		String link = "http://localhost:3000/" + page + "#token=";
		return await().until(() -> emailsTo(username).stream().filter(text -> text.contains(link))
				.reduce((first, last) -> last).map(text -> text.split(link)[1].split("\\s")[0]).orElse(null),
				token -> token != null);
	}

	private List<String> emailsTo(String username) {
		ArgumentCaptor<SimpleMailMessage> emails = ArgumentCaptor.captor();
		verify(mail, atLeast(0)).send(emails.capture());
		return emails.getAllValues().stream().filter(email -> email.getTo()[0].equals(username + "@example.com"))
				.map(SimpleMailMessage::getText).toList();
	}

	private void aMinuteLater(String username) {
		database.sql("""
				update email_links set sent_at = sent_at - interval '1 minute'
				where user_id = (select id from users where username = ?)""").param(username).update();
	}

}
