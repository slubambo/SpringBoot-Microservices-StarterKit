package com.microservices.templateservice;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import com.microservices.test.FakeUserService;
import com.microservices.test.TestDatabase;
import com.microservices.test.TestKafka;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.microservices.test.Requests.send;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("events")
@AutoConfigureRestTestClient
@Import({ TestDatabase.class, TestKafka.class, FakeUserService.Config.class })
class WelcomeNoteTests {

	private static final String TOPIC = "user-signed-up";

	private static final AtomicLong NEXT_USER = new AtomicLong(100);

	@Autowired
	private RestTestClient client;

	@Autowired
	private FakeUserService userService;

	@Autowired
	private KafkaTemplate<String, String> kafka;

	@Autowired
	private ConsumerFactory<String, String> consumers;

	@Test
	void aNewUserFindsAWelcomeNoteOfTheirOwn() {
		long user = NEXT_USER.getAndIncrement();

		publish(signUpOf(user));

		waitForNotes(user, 1);
		send(client, HttpMethod.GET, "/template/notes", tokenOf(user), null).expectBody()
				.jsonPath("$.content[0].title").isEqualTo("Welcome")
				.jsonPath("$.content[0].createdBy").isEqualTo(user);
	}

	@Test
	void anEventThatArrivesTwiceGivesOneNote() {
		long user = NEXT_USER.getAndIncrement();
		long nextUser = NEXT_USER.getAndIncrement();
		String event = signUpOf(user);

		publish(event);
		publish(event);
		publish(signUpOf(nextUser));

		waitForNotes(nextUser, 1); // By then, the ones before it have been handled
		waitForNotes(user, 1);
	}

	@Test
	void anEventThatCannotBeReadIsSetAsideAndTheNextOneIsHandled() {
		long user = NEXT_USER.getAndIncrement();
		String broken = "not an event " + user;

		publish(broken);
		publish(signUpOf(user));

		waitForNotes(user, 1);
		try (var consumer = consumers.createConsumer("test", "")) {
			consumer.subscribe(List.of(TOPIC + "-dlt"));
			await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(consumer.poll(Duration.ofSeconds(1)))
					.extracting(ConsumerRecord::value).contains(broken));
		}
	}

	private static String signUpOf(long user) {
		return "{\"id\":\"" + UUID.randomUUID() + "\",\"userId\":" + user + ",\"signedUpAt\":\"2026-01-01T00:00:00Z\"}";
	}

	/** Always with the same key, so that the events are handled in this order. */
	private void publish(String event) {
		kafka.send(TOPIC, "same", event).join();
	}

	private void waitForNotes(long user, int number) {
		await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> send(client, HttpMethod.GET, "/template/notes",
				tokenOf(user), null).expectStatus().isOk().expectBody().jsonPath("$.page.totalElements").isEqualTo(number));
	}

	private String tokenOf(long user) {
		return userService.tokenFor(user, "user" + user, "USER");
	}

}
