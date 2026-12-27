package com.microservices.userservice.account;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.microservices.userservice.token.TokenService;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountService {

	/** What BCrypt can handle. A letter outside the English alphabet takes two bytes or more. */
	private static final int MAX_PASSWORD_BYTES = 72;

	private final UserRepository users;

	private final SignInRepository signIns;

	private final PasswordEncoder passwordEncoder;

	private final TokenService tokens;

	private final EmailLinks links;

	private final EmailSettings emailSettings;

	private final ApplicationEventPublisher events;

	private final String hashForUnknownUsers;

	AccountService(UserRepository users, SignInRepository signIns, PasswordEncoder passwordEncoder,
			ApplicationEventPublisher events,
			TokenService tokens, EmailLinks links, EmailSettings emailSettings) {
		this.users = users;
		this.signIns = signIns;
		this.passwordEncoder = passwordEncoder;
		this.tokens = tokens;
		this.links = links;
		this.emailSettings = emailSettings;
		this.events = events;
		this.hashForUnknownUsers = passwordEncoder.encode("no user has this password");
	}

	@Transactional
	public AccountDetails signUp(SignUpRequest request) {
		return create(request, Set.of(Role.USER), false);
	}

	@Transactional
	AccountDetails create(SignUpRequest request, Set<Role> roles, boolean emailConfirmed) {
		User user = new User(request.name(), request.username(), request.email(),
				encode(request.password()), roles);
		if (emailConfirmed) {
			user.confirmEmail();
		}
		// Asking first keeps the address out of the logs, where a refused insert would leave it
		if (users.existsByUsername(user.getUsername()) || users.existsByEmail(user.getEmail())) {
			throw taken();
		}
		try {
			users.saveAndFlush(user);
		}
		catch (DataIntegrityViolationException ex) { // Someone else took it just now
			throw taken();
		}
		events.publishEvent(new UserSignedUp(UUID.randomUUID(), user.getId(), user.getCreatedAt()));
		return AccountDetails.of(user);
	}

	private String encode(String password) {
		if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That password is too long.");
		}
		return passwordEncoder.encode(password);
	}

	private static ResponseStatusException taken() {
		return new ResponseStatusException(HttpStatus.CONFLICT, "That username or email is already taken.");
	}

	@Transactional
	public SignInResponse signIn(SignInRequest request) {
		String login = User.normalise(request.usernameOrEmail());
		User user = users.findByUsernameOrEmail(login, login).orElse(null);

		// Check a password even when there is no such user. Otherwise a faster answer would
		// reveal which accounts exist.
		String hash = user != null ? user.getPassword() : hashForUnknownUsers;
		if (!passwordEncoder.matches(request.password(), hash) || user == null) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong username or password.");
		}
		if (user.getStatus() != Status.ACTIVE) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This account is not active.");
		}
		if (emailSettings.confirmationRequired() && !user.isEmailConfirmed()) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Confirm your email address first.");
		}

		Instant now = Instant.now();
		signIns.forgetExpired(user.getId(), now);
		SignIn signIn = signIns.save(new SignIn(user, now.plus(tokens.lifetime())));
		TokenService.Token token = tokens.issueFor(user, signIn.getId());
		return new SignInResponse(token.value(), "Bearer", token.lifetime().toSeconds(), AccountDetails.of(user));
	}

	@Transactional
	public void signOut(UUID signInId) {
		signIns.end(signInId);
	}

	/** Ends the user's other sign-ins, in case someone else knew the old password. */
	@Transactional
	public void changePassword(Long id, UUID signInId, ChangePasswordRequest request) {
		User user = find(id);
		if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That is not your current password.");
		}
		user.setPassword(encode(request.newPassword()));
		links.cancel(id, EmailLinks.Purpose.CHOOSE_PASSWORD);
		signIns.endOthers(id, signInId);
	}

	/** Sets a new password with a link from an email, and ends all of the user's sign-ins. */
	@Transactional
	public void resetPassword(ResetPasswordRequest request) {
		User user = userOf(request.token(), EmailLinks.Purpose.CHOOSE_PASSWORD);
		user.setPassword(encode(request.newPassword()));
		user.confirmEmail(); // They could read the email
		signIns.endAll(user.getId());
	}

	@Transactional
	public void confirmEmail(String token) {
		userOf(token, EmailLinks.Purpose.CONFIRM_EMAIL).confirmEmail();
	}

	/** If the request fails after this, the transaction is undone and the link still works. */
	private User userOf(String token, EmailLinks.Purpose purpose) {
		return links.use(token, purpose).map(this::find).orElseThrow(() -> new ResponseStatusException(
				HttpStatus.BAD_REQUEST, "This link does not work any more. Ask for a new one."));
	}

	/** The user who signed in, unless they have signed out since or their account is no longer active. */
	@Transactional(readOnly = true)
	public Optional<User> whoIsSignedIn(UUID signInId) {
		return signIns.findById(signInId).map(SignIn::getUser).filter(user -> user.getStatus() == Status.ACTIVE);
	}

	@Transactional(readOnly = true)
	public User find(Long id) {
		return users.findById(id)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no user " + id + "."));
	}

	@Transactional(readOnly = true)
	public Page<AccountDetails> list(Pageable page) {
		return users.findAll(page).map(AccountDetails::of);
	}

	@Transactional
	public AccountDetails changeStatus(Long id, Status status) {
		User user = find(id);
		user.setStatus(status);
		if (status != Status.ACTIVE) {
			// Otherwise a stolen token would work again when the account is made active again
			signIns.endAll(id);
		}
		return AccountDetails.of(user);
	}

	@Transactional
	public AccountDetails changeRoles(Long id, Set<Role> roles) {
		User user = find(id);
		user.setRoles(roles);
		return AccountDetails.of(user);
	}

}
