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

	private final ApplicationEventPublisher events;

	private final String hashForUnknownUsers;

	AccountService(UserRepository users, SignInRepository signIns, PasswordEncoder passwordEncoder, TokenService tokens,
			ApplicationEventPublisher events) {
		this.users = users;
		this.signIns = signIns;
		this.passwordEncoder = passwordEncoder;
		this.tokens = tokens;
		this.events = events;
		this.hashForUnknownUsers = passwordEncoder.encode("no user has this password");
	}

	@Transactional
	public AccountDetails signUp(SignUpRequest request) {
		return create(request, Set.of(Role.USER));
	}

	@Transactional
	AccountDetails create(SignUpRequest request, Set<Role> roles) {
		if (request.password().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That password is too long.");
		}
		User user = new User(request.name(), request.username(), request.email(),
				passwordEncoder.encode(request.password()), roles);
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

		Instant now = Instant.now();
		signIns.forgetExpired(user.getId(), now);
		SignIn signIn = signIns.save(new SignIn(user, now.plus(tokens.lifetime())));
		TokenService.Token token = tokens.issueFor(user, signIn.getId());
		return new SignInResponse(token.value(), "Bearer", token.lifetime().toSeconds(), AccountDetails.of(user));
	}

	@Transactional
	public void signOut(UUID signInId) {
		signIns.deleteById(signInId);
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
