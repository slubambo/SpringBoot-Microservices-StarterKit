package com.microservices.userservice.event;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

import com.microservices.test.TestDatabase;
import com.microservices.userservice.account.AccountService;
import com.microservices.userservice.account.SignUpRequest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;

import static com.microservices.test.Requests.send;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** The events are sent by hand here, so that the tests decide when Kafka is away. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = { "app.events.send-every=1h", "spring.kafka.admin.auto-create=false" })
@ActiveProfiles("events")
@AutoConfigureRestTestClient
@Import(TestDatabase.class)
class OutboxTests {

	@Autowired
	private RestTestClient client;

	@Autowired
	private Outbox outbox;

	@Autowired
	private AccountService accounts;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	private JdbcClient database;

	@MockitoBean
	private KafkaTemplate<String, String> kafka;

	@BeforeEach
	void emptyOutbox() {
		database.sql("delete from outbox").update();
	}

	@Test
	void aSignUpIsAnnouncedWithoutPersonalDetails() throws InterruptedException {
		given(kafka.send(any(), any(), any())).willReturn(CompletableFuture.completedFuture(null));
		signUp("amina", 201);

		outbox.send();

		ArgumentCaptor<String> event = ArgumentCaptor.captor();
		verify(kafka).send(eq("user-signed-up"), any(), event.capture());
		assertThat(event.getValue()).contains("\"id\":", "\"userId\":", "\"signedUpAt\":").doesNotContain("amina");
		assertThat(eventsWaiting()).isZero();
	}

	@Test
	void whenKafkaIsAwayTheSignUpWorksAndTheEventIsSentLater() throws InterruptedException {
		given(kafka.send(any(), any(), any())).willThrow(new KafkaException("away"));
		signUp("brian", 201);

		outbox.send();
		assertThat(eventsWaiting()).isEqualTo(1);

		willReturn(CompletableFuture.failedFuture(new KafkaException("still away"))).given(kafka).send(any(), any(), any());
		outbox.send();
		assertThat(eventsWaiting()).isEqualTo(1);

		willReturn(CompletableFuture.completedFuture(null)).given(kafka).send(any(), any(), any());
		outbox.send();
		assertThat(eventsWaiting()).isZero();
	}

	@Test
	void aSignUpThatIsUndoneIsNotAnnounced() throws InterruptedException {
		transaction.executeWithoutResult(status -> {
			accounts.signUp(new SignUpRequest("Carol", "carol", "carol@example.com", "correct-horse"));
			assertThat(eventsWaiting()).isEqualTo(1);
			status.setRollbackOnly();
		});

		outbox.send();

		assertThat(eventsWaiting()).isZero();
		verify(kafka, never()).send(any(), any(), any());
	}

	private void signUp(String username, int status) {
		send(client, HttpMethod.POST, "/auth/sign-up", null, Map.of("name", "Test User", "username", username, "email",
				username + "@example.com", "password", "correct-horse")).expectStatus().isEqualTo(status);
	}

	private long eventsWaiting() {
		return database.sql("select count(*) from outbox").query(Long.class).single();
	}

}
