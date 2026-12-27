package com.microservices.userservice.token;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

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

	public record Token(String value, Duration lifetime) {
	}

	private final JwtEncoder encoder;

	private final TokenSettings settings;

	TokenService(JwtEncoder encoder, TokenSettings settings) {
		this.encoder = encoder;
		this.settings = settings;
	}

	public Token issueFor(User user) {
		return issue(user.getId().toString(), user.getUsername(),
				user.getRoles().stream().map(Role::name).sorted().toList(), GATEWAY, settings.lifetime());
	}

	/** A token for the same caller that works at one service, and no longer than the one it is made from. */
	Token issueForService(Jwt callersToken, String service) {
		Duration timeLeft = Duration.between(Instant.now(), callersToken.getExpiresAt());
		Duration lifetime = timeLeft.compareTo(settings.serviceTokenLifetime()) < 0 ? timeLeft
				: settings.serviceTokenLifetime();
		return issue(callersToken.getSubject(), callersToken.getClaimAsString("username"),
				callersToken.getClaimAsStringList("roles"), service, lifetime);
	}

	private Token issue(String userId, String username, List<String> roles, String audience, Duration lifetime) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(settings.issuer())
				.subject(userId)
				.audience(List.of(audience))
				.issuedAt(now)
				.expiresAt(now.plus(lifetime))
				.claim("username", username)
				.claim("roles", roles)
				.build();
		return new Token(encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue(), lifetime);
	}

}
