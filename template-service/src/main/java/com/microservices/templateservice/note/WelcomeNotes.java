package com.microservices.templateservice.note;

import java.util.UUID;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import org.springframework.kafka.support.converter.RecordMessageConverter;
import org.springframework.kafka.support.converter.StringJacksonJsonMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Gives every new user a first note. Shows how to react to an event from another service. */
@Component
@Profile("events")
class WelcomeNotes {

	/** The parts of the event that this service needs. The user service can add others without breaking it. */
	record UserSignedUp(UUID id, Long userId) {
	}

	private final NoteRepository notes;

	private final JdbcClient database;

	WelcomeNotes(NoteRepository notes, JdbcClient database) {
		this.notes = notes;
		this.database = database;
	}

	/** Runs outside a request, so there is no caller and the author has to be given. */
	@KafkaListener(topics = "user-signed-up")
	@Transactional
	void welcome(UserSignedUp event) {
		if (isNew(event.id())) {
			notes.save(new Note("Welcome", "This is your first note. You can change or delete it.", event.userId()));
		}
	}

	/** The same event can arrive twice, for example after a restart. Remembered together with the note. */
	private boolean isNew(UUID eventId) {
		return database.sql("insert into handled_events (id) values (?) on conflict do nothing").param(eventId)
				.update() == 1;
	}

	@Configuration(proxyBeanMethods = false)
	@Profile("events")
	static class Setup {

		@Bean
		RecordMessageConverter eventsAreJson() {
			return new StringJacksonJsonMessageConverter();
		}

		/**
		 * Tries a failed event again for about a minute. After that, it goes to a topic with the
		 * same name and "-dlt" at the end, where somebody can look at it, and the next one is handled.
		 */
		@Bean
		CommonErrorHandler setFailedEventsAside(KafkaTemplate<Object, Object> kafka) {
			ExponentialBackOffWithMaxRetries wait = new ExponentialBackOffWithMaxRetries(6);
			wait.setInitialInterval(1000);
			wait.setMultiplier(2);
			return new DefaultErrorHandler(new DeadLetterPublishingRecoverer(kafka), wait);
		}

	}

}
