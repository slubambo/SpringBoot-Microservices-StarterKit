package com.microservices.userservice.account;

import java.net.URI;

import com.microservices.common.security.Caller;
import com.microservices.userservice.token.TokenService;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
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

	/** Ends this sign-in only. The same user stays signed in on other devices. */
	@PostMapping("/sign-out")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void signOut(Caller caller, @Parameter(hidden = true) @AuthenticationPrincipal Jwt token) {
		accounts.signOut(TokenService.signInOf(token));
	}

}
