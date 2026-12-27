package com.microservices.userservice.account;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The secret tokens in the links that users get by email. Each works once, for a limited time
 * and for one purpose. Only a hash is stored, so a copy of the database holds no working links.
 */
@Component
class EmailLinks {

	enum Purpose {
		CHOOSE_PASSWORD, CONFIRM_EMAIL
	}

	private static final SecureRandom random = new SecureRandom();

	private final JdbcClient database;

	EmailLinks(JdbcClient database) {
		this.database = database;
	}

	/**
	 * Replaces the user's last link for the same purpose.
	 *
	 * @return the token, or nothing if the last link is less than a minute old, so that nobody can
	 * fill another person's mailbox
	 */
	Optional<String> create(Long userId, Purpose purpose, Duration lifetime) {
		byte[] bytes = new byte[32];
		random.nextBytes(bytes);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		int stored = database.sql("""
				insert into email_links (user_id, purpose, token_hash, sent_at, expires_at)
				values (:userId, :purpose, :hash, now(), now() + make_interval(secs => :seconds))
				on conflict (user_id, purpose) do update
				set token_hash = excluded.token_hash, sent_at = excluded.sent_at, expires_at = excluded.expires_at
				where email_links.sent_at < now() - interval '1 minute'""")
				.param("userId", userId).param("purpose", purpose.name()).param("hash", hash(token))
				.param("seconds", lifetime.toSeconds()).update();
		return stored == 1 ? Optional.of(token) : Optional.empty();
	}

	/** Uses the link up, and says whose it was. Empty if it is unknown, used or expired. */
	Optional<Long> use(String token, Purpose purpose) {
		return database.sql("""
				delete from email_links where token_hash = :hash and purpose = :purpose and expires_at > now()
				returning user_id""")
				.param("hash", hash(token)).param("purpose", purpose.name()).query(Long.class).optional();
	}

	void cancel(Long userId, Purpose purpose) {
		database.sql("delete from email_links where user_id = :userId and purpose = :purpose")
				.param("userId", userId).param("purpose", purpose.name()).update();
	}

	/** A fast hash is enough here, because nobody can guess 32 random bytes. */
	private static String hash(String token) {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hash);
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex); // Every Java has SHA-256
		}
	}

}
