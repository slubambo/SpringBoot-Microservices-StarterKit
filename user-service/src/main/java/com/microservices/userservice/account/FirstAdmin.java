package com.microservices.userservice.account;

import java.util.Set;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

/** Creates an administrator at startup when app.admin is configured and that user does not exist yet. */
@Component
class FirstAdmin implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(FirstAdmin.class);

	@ConfigurationProperties("app.admin")
	record Settings(String username, String email, String password) {
	}

	private final Settings settings;

	private final AccountService accounts;

	private final UserRepository users;

	FirstAdmin(Settings settings, AccountService accounts, UserRepository users) {
		this.settings = settings;
		this.accounts = accounts;
		this.users = users;
	}

	@Override
	public void run(ApplicationArguments args) {
		boolean configured = Stream.of(settings.username(), settings.email(), settings.password())
				.allMatch(StringUtils::hasText);
		if (!configured || users.existsByUsername(User.normalise(settings.username()))) {
			return;
		}
		try {
			accounts.create(
					new SignUpRequest("Administrator", settings.username(), settings.email(), settings.password()),
					Set.of(Role.USER, Role.ADMIN), true);
			log.info("Created the first administrator, {}", settings.username());
		}
		catch (ResponseStatusException ex) {
			log.warn("Could not create the first administrator, {}: {}", settings.username(), ex.getReason());
		}
	}

}
