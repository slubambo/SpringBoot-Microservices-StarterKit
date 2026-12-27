package com.microservices.userservice.account;

import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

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
		if (!StringUtils.hasText(settings.username()) || !StringUtils.hasText(settings.password())
				|| users.existsByUsername(User.normalise(settings.username()))) {
			return;
		}
		accounts.create(new SignUpRequest("Administrator", settings.username(), settings.email(), settings.password()),
				Set.of(Role.USER, Role.ADMIN));
		log.info("Created the first administrator, {}", settings.username());
	}

}
