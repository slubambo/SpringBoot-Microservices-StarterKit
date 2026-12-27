package com.microservices.userservice.account;

import java.net.URI;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
class AuthenticationController {

	private final AccountService accounts;

	AuthenticationController(AccountService accounts) {
		this.accounts = accounts;
	}

	@PostMapping("/sign-up")
	ResponseEntity<AccountDetails> signUp(@Valid @RequestBody SignUpRequest request) {
		AccountDetails account = accounts.signUp(request);
		return ResponseEntity.created(URI.create("/user/" + account.id())).body(account);
	}

	@PostMapping("/sign-in")
	SignInResponse signIn(@Valid @RequestBody SignInRequest request) {
		return accounts.signIn(request);
	}

}
