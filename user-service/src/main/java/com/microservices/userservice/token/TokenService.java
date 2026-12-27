package com.microservices.userservice.token;

import java.time.Duration;
import java.time.Instant;

import com.microservices.userservice.account.Role;
import com.microservices.userservice.account.User;

import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class TokenService {

	public record Token(String value, Duration lifetime) {
	}

	private final JwtEncoder encoder;

	private final TokenSettings settings;

	TokenService(JwtEncoder encoder, TokenSettings settings) {
		this.encoder = encoder;
		this.settings = settings;
	}

	public Token issueFor(User user) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(settings.issuer())
				.subject(user.getId().toString())
				.issuedAt(now)
				.expiresAt(now.plus(settings.lifetime()))
				.claim("username", user.getUsername())
				.claim("roles", user.getRoles().stream().map(Role::name).sorted().toList())
				.build();
		return new Token(encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue(), settings.lifetime());
	}

}
