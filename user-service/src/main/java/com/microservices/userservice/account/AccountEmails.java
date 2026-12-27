package com.microservices.userservice.account;

import java.time.Duration;
import java.util.function.Predicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Sends the emails about an account. This happens in the background, so that nobody has to wait
 * for the mail server, and so that a slower answer does not reveal which accounts exist.
 *
 * <p>The texts leave out the user's name. Anyone can sign up with someone else's address, and
 * could otherwise use the name to send them a message.
 */
@Component
class AccountEmails {

	private static final Logger log = LoggerFactory.getLogger(AccountEmails.class);

	private final UserRepository users;

	private final EmailLinks links;

	private final EmailSettings settings;

	private final JavaMailSender mail;

	AccountEmails(UserRepository users, EmailLinks links, EmailSettings settings, JavaMailSender mail) {
		this.users = users;
		this.links = links;
		this.settings = settings;
		this.mail = mail;
	}

	/** Does nothing if there is no active account with this address. */
	@Async
	void sendPasswordLink(String email) {
		send(email, user -> true, EmailLinks.Purpose.CHOOSE_PASSWORD, settings.passwordLinkLifetime(),
				"Choose a new password", """
						Someone asked for a new password for the account with this email address.

						To choose one, open this link. It works once, for %2$s:
						%1$s

						If this was not you, you can ignore this email. Your password stays the same.
						""", "reset-password");
	}

	/** Does nothing if there is no active account with this address, or if it is already confirmed. */
	@Async
	void sendConfirmationLink(String email) {
		send(email, user -> !user.isEmailConfirmed(), EmailLinks.Purpose.CONFIRM_EMAIL,
				settings.confirmationLinkLifetime(), "Confirm your email address", """
						Someone signed up with this email address.

						If this was you, open this link to confirm the address. It works once, for %2$s:
						%1$s

						If this was not you, you can ignore this email.
						""", "confirm-email");
	}

	private void send(String email, Predicate<User> wanted, EmailLinks.Purpose purpose, Duration lifetime,
			String subject, String text, String page) {
		users.findByEmail(User.normalise(email)).filter(user -> user.getStatus() == Status.ACTIVE).filter(wanted)
				.ifPresent(user -> links.create(user.getId(), purpose, lifetime).ifPresent(token -> {
					SimpleMailMessage message = new SimpleMailMessage();
					message.setFrom(settings.from());
					message.setTo(user.getEmail());
					message.setSubject(subject);
					message.setText(text.formatted(settings.webAppUrl() + "/" + page + "#token=" + token, inWords(lifetime)));
					deliver(message, user, purpose);
				}));
	}

	private void deliver(SimpleMailMessage message, User user, EmailLinks.Purpose purpose) {
		try {
			mail.send(message);
		}
		catch (MailException ex) {
			links.cancel(user.getId(), purpose); // So that they can ask again without waiting a minute
			// The mail server may repeat the address in its answer
			log.warn("Could not send \"{}\" to user {}: {}", message.getSubject(), user.getId(),
					ex.toString().replace(user.getEmail(), "their address"));
		}
	}

	private static String inWords(Duration lifetime) {
		long minutes = lifetime.toMinutes();
		return minutes % 60 != 0 ? count(minutes, "minute") : count(minutes / 60, "hour");
	}

	private static String count(long number, String unit) {
		return number + " " + unit + (number == 1 ? "" : "s");
	}

}
