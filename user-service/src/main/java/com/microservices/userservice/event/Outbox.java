package com.microservices.userservice.event;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.microservices.userservice.account.UserSignedUp;

import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends events to Kafka without losing any. An event is first stored in the database, in the
 * same transaction as the change it is about. So there is an event for every change, and none
 * for a change that was undone. It is then sent, and tried again for as long as Kafka is away.
 *
 * <p>If this service stops between sending an event and removing it here, it sends the event
 * again. Services that listen have to expect that.
 */
@Component
@Profile("events")
class Outbox {

	static final String USER_SIGNED_UP = "user-signed-up";

	private static final Logger log = LoggerFactory.getLogger(Outbox.class);

	private record StoredEvent(UUID id, String topic, String messageKey, String payload) {
	}

	private final JdbcClient database;

	private final KafkaTemplate<String, String> kafka;

	private final JsonMapper json;

	Outbox(JdbcClient database, KafkaTemplate<String, String> kafka, JsonMapper json) {
		this.database = database;
		this.kafka = kafka;
		this.json = json;
	}

	@EventListener
	@Transactional(propagation = Propagation.MANDATORY)
	void store(UserSignedUp event) {
		// Kafka keeps events with the same key in order, here those about one user
		database.sql("insert into outbox (id, topic, message_key, payload) values (?, ?, ?, ?)")
				.params(event.id(), USER_SIGNED_UP, event.userId().toString(), json.writeValueAsString(event)).update();
	}

	/** Copies of this service take turns: each skips the events that another one is sending. */
	@Scheduled(fixedDelayString = "${app.events.send-every}")
	@Transactional
	void send() throws InterruptedException {
		List<StoredEvent> events = database.sql("""
				select id, topic, message_key, payload from outbox order by position limit 100
				for update skip locked""").query(StoredEvent.class).list();
		for (StoredEvent event : events) {
			try {
				kafka.send(event.topic(), event.messageKey(), event.payload()).get(5, TimeUnit.SECONDS);
			}
			catch (KafkaException | ExecutionException | TimeoutException ex) {
				log.warn("Kafka cannot be reached, so events wait in the outbox: {}", ex.toString());
				return;
			}
			database.sql("delete from outbox where id = ?").param(event.id()).update();
		}
	}

	@Configuration(proxyBeanMethods = false)
	@EnableScheduling
	@Profile("events")
	static class Setup {

		@Bean
		NewTopic userSignedUp() {
			return TopicBuilder.name(USER_SIGNED_UP).partitions(3).build();
		}

	}

}
