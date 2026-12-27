package com.microservices.userservice.token;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.microservices.userservice.account.Role;
import com.microservices.userservice.account.User;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class TokenService {

	/** Clients only talk to the gateway, so that is the only place where their token works. */
	private static final String GATEWAY = "api-gateway";

	private static final String SIGN_IN = "sid";

	public record Token(String value, Duration lifetime) {
	}

	private final JwtEncoder encoder;

	private final TokenSettings settings;

	TokenService(JwtEncoder encoder, TokenSettings settings) {
		this.encoder = encoder;
		this.settings = settings;
	}

	/** How long someone stays signed in. */
	public Duration lifetime() {
		return settings.lifetime();
	}

	public Token issueFor(User user, UUID signInId) {
		return issue(user, signInId, GATEWAY, settings.lifetime());
	}

	/** A token for the same sign-in that works at one service, and no longer than the one it is made from. */
	Token issueForService(User user, Jwt callersToken, String service) {
		Duration timeLeft = Duration.between(Instant.now(), callersToken.getExpiresAt());
		Duration lifetime = timeLeft.compareTo(settings.serviceTokenLifetime()) < 0 ? timeLeft
				: settings.serviceTokenLifetime();
		return issue(user, signInOf(callersToken), service, lifetime);
	}

	/** The sign-in that a token belongs to. */
	public static UUID signInOf(Jwt token) {
		return UUID.fromString(token.getClaimAsString(SIGN_IN));
	}

	private Token issue(User user, UUID signInId, String audience, Duration lifetime) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(settings.issuer())
				.subject(user.getId().toString())
				.audience(List.of(audience))
				.issuedAt(now)
				.expiresAt(now.plus(lifetime))
				.claim(SIGN_IN, signInId.toString())
				.claim("username", user.getUsername())
				.claim("roles", user.getRoles().stream().map(Role::name).sorted().toList())
				.build();
		return new Token(encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue(), lifetime);
	}

}
