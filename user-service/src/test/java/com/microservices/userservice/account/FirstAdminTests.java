package com.microservices.userservice.account;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class FirstAdminTests {

	private final AccountService accounts = mock();

	private final UserRepository users = mock();

	@ParameterizedTest
	@CsvSource({ "'', boss@example.com, secret-1", "boss, '', secret-1", "boss, boss@example.com, ''" })
	void allThreeSettingsAreNeeded(String username, String email, String password) {
		start(username, email, password);

		verifyNoInteractions(accounts);
	}

	@Test
	void theServiceStillStartsWhenTheEmailIsTaken() {
		given(accounts.create(any(), any(), anyBoolean())).willThrow(new ResponseStatusException(HttpStatus.CONFLICT));

		assertThatCode(() -> start("boss", "taken@example.com", "secret-1")).doesNotThrowAnyException();
	}

	private void start(String username, String email, String password) {
		new FirstAdmin(new FirstAdmin.Settings(username, email, password), accounts, users).run(null);
	}

}
