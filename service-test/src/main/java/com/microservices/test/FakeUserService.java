package com.microservices.test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

/**
 * Stands in for the user service, so that a service or the gateway can be tested alone. It
 * publishes a public key, signs tokens with {@link #tokenFor}, and gives canned answers set
 * with {@link #respond}. Import {@link Config} in a test to use it.
 */
public class FakeUserService implements AutoCloseable {

	public static final String ISSUER = "https://starter-kit.test";

	private record Answer(int status, String json) {
	}

	private volatile RSAKey key = newKey();

	private final Map<String, Answer> answers = new ConcurrentHashMap<>();

	private final Map<String, String> tokensReceived = new ConcurrentHashMap<>();

	private final HttpServer server;

	public FakeUserService() throws IOException {
		server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		server.createContext("/", exchange -> {
			String path = exchange.getRequestURI().getPath();
			String token = exchange.getRequestHeaders().getFirst("Authorization");
			tokensReceived.put(path, token == null ? "" : token);
			Answer answer = answers.getOrDefault(path, new Answer(404, "{}"));
			byte[] body = answer.json().getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(answer.status(), body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		publishKey();
		server.start();
	}

	/** What happens when the user service restarts without a permanent key. */
	public void changeKey() {
		key = newKey();
		publishKey();
	}

	private void publishKey() {
		respond("/.well-known/jwks.json", 200, new JWKSet(key.toPublicJWK()).toString());
	}

	public String url() {
		return "http://localhost:" + server.getAddress().getPort();
	}

	/** Sets the answer for a path. */
	public void respond(String path, int status, String json) {
		answers.put(path, new Answer(status, json));
	}

	/** The Authorization header of the last request to a path, or null if there was no request. */
	public String authorizationReceivedAt(String path) {
		return tokensReceived.get(path);
	}

	public String tokenFor(long userId, String username, String... roles) {
		return token(key, ISSUER, userId, username, Duration.ofMinutes(5), roles);
	}

	public String expiredToken() {
		return token(key, ISSUER, 1, "expired", Duration.ofMinutes(-5), "USER");
	}

	public String tokenFromAnotherIssuer() {
		return token(key, "https://somebody-else.test", 1, "stranger", Duration.ofMinutes(5), "USER");
	}

	public String tokenSignedWithAnotherKey() {
		return token(newKey(), ISSUER, 1, "forged", Duration.ofMinutes(5), "ADMIN");
	}

	private static String token(RSAKey key, String issuer, long userId, String username, Duration lifetime,
			String... roles) {
		Instant now = Instant.now();
		var claims = new JWTClaimsSet.Builder().issuer(issuer).subject(Long.toString(userId))
				.claim("username", username).claim("roles", List.of(roles)).issueTime(Date.from(now.minusSeconds(600)))
				.expirationTime(Date.from(now.plus(lifetime))).build();
		var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
		try {
			token.sign(new RSASSASigner(key));
		}
		catch (JOSEException ex) {
			throw new IllegalStateException(ex);
		}
		return token.serialize();
	}

	private static RSAKey newKey() {
		try {
			return new RSAKeyGenerator(2048).keyIDFromThumbprint(true).generate();
		}
		catch (JOSEException ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Override
	public void close() {
		server.stop(0);
	}

	/** Starts the fake and points the application under test at it. */
	@TestConfiguration(proxyBeanMethods = false)
	public static class Config {

		@Bean
		FakeUserService fakeUserService() throws IOException {
			return new FakeUserService();
		}

		@Bean
		DynamicPropertyRegistrar fakeUserServiceProperties(FakeUserService fake) {
			return registry -> {
				registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
						() -> fake.url() + "/.well-known/jwks.json");
				registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
				registry.add("spring.cloud.discovery.client.simple.instances.user-service[0].uri", fake::url);
			};
		}

	}

}
