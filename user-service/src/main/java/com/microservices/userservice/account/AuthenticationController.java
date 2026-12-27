package com.microservices.userservice.account;

import java.net.URI;

import com.microservices.common.security.Caller;
import com.microservices.userservice.token.TokenService;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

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

	record EmailAddress(@NotBlank String email) {
	}

	record LinkToken(@NotBlank String token) {
	}

	private final AccountService accounts;

	private final AccountEmails emails;

	AuthenticationController(AccountService accounts, AccountEmails emails) {
		this.accounts = accounts;
		this.emails = emails;
	}

	@PostMapping("/sign-up")
	ResponseEntity<AccountDetails> signUp(@Valid @RequestBody SignUpRequest request) {
		AccountDetails account = accounts.signUp(request);
		emails.sendConfirmationLink(account.email());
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

	/** Ends all other sign-ins of this user. */
	@PostMapping("/change-password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void changePassword(Caller caller, @Parameter(hidden = true) @AuthenticationPrincipal Jwt token,
			@Valid @RequestBody ChangePasswordRequest request) {
		accounts.changePassword(caller.id(), TokenService.signInOf(token), request);
	}

	/** Sends a link to choose a new password. The answer is the same when there is no such account. */
	@PostMapping("/forgot-password")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void forgotPassword(@Valid @RequestBody EmailAddress request) {
		emails.sendPasswordLink(request.email());
	}

	/** Takes the token from that link. Ends all sign-ins of this user. */
	@PostMapping("/reset-password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
		accounts.resetPassword(request);
	}

	/** Takes the token from the link that a new user gets. */
	@PostMapping("/confirm-email")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void confirmEmail(@Valid @RequestBody LinkToken request) {
		accounts.confirmEmail(request.token());
	}

	/** Sends that link again. The answer is the same when there is no such account. */
	@PostMapping("/resend-confirmation")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void resendConfirmation(@Valid @RequestBody EmailAddress request) {
		emails.sendConfirmationLink(request.email());
	}

}
