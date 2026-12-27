package com.microservices.test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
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
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

/**
 * Stands in for the user service, so that a service or the gateway can be tested alone. It
 * publishes a public key, signs tokens with {@link #tokenFor}, exchanges them for tokens that
 * work at another service, and gives canned answers set with {@link #respond}. Import
 * {@link Config} in a test to use it.
 */
public class FakeUserService implements AutoCloseable {

	public static final String ISSUER = "https://starter-kit.test";

	private record Answer(int status, String json) {
	}

	private volatile RSAKey key = newKey();

	private final Map<String, Answer> answers = new ConcurrentHashMap<>();

	private final Map<String, String> tokensReceived = new ConcurrentHashMap<>();

	private final HttpServer server;

	private final String testedService;

	/** @param testedService the service under test, which is where the tokens work */
	public FakeUserService(String testedService) throws IOException {
		this.testedService = testedService;
		server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		server.createContext("/", exchange -> {
			String path = exchange.getRequestURI().getPath();
			String token = exchange.getRequestHeaders().getFirst("Authorization");
			tokensReceived.put(path, token == null ? "" : token);
			Answer answer = answers.get(path);
			if (answer == null) {
				answer = path.equals("/token") ? exchangeToken(exchange) : new Answer(404, "{}");
			}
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

	/** Goes back to exchanging tokens or answering 404 at a path. */
	public void forget(String path) {
		answers.remove(path);
	}

	/** The claims of the token in the last request to a path. */
	public JWTClaimsSet tokenReceivedAt(String path) {
		try {
			return SignedJWT.parse(authorizationReceivedAt(path).substring("Bearer ".length())).getJWTClaimsSet();
		}
		catch (ParseException ex) {
			throw new IllegalStateException(ex);
		}
	}

	public String tokenFor(long userId, String username, String... roles) {
		return token(key, ISSUER, testedService, userId, username, Duration.ofMinutes(5), roles);
	}

	public String expiredToken() {
		return token(key, ISSUER, testedService, 1, "expired", Duration.ofMinutes(-5), "USER");
	}

	public String tokenFromAnotherIssuer() {
		return token(key, "https://somebody-else.test", testedService, 1, "stranger", Duration.ofMinutes(5), "USER");
	}

	public String tokenSignedWithAnotherKey() {
		return token(newKey(), ISSUER, testedService, 1, "forged", Duration.ofMinutes(5), "ADMIN");
	}

	public String tokenForAnotherService() {
		return token(key, ISSUER, "another-service", 1, "leaked", Duration.ofMinutes(5), "ADMIN");
	}

	/** Does what the user service does at /token, for the service under test. */
	private Answer exchangeToken(HttpExchange exchange) throws IOException {
		Map<String, String> form = new HashMap<>();
		for (String field : new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).split("&")) {
			String[] parts = field.split("=", 2);
			form.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
		}
		try {
			JWTClaimsSet caller = SignedJWT.parse(form.get("subject_token")).getJWTClaimsSet();
			String token = token(key, ISSUER, form.get("audience"), Long.parseLong(caller.getSubject()),
					caller.getStringClaim("username"), Duration.ofMinutes(5), caller.getStringArrayClaim("roles"));
			return new Answer(200, "{\"access_token\":\"" + token + "\",\"token_type\":\"Bearer\",\"expires_in\":300}");
		}
		catch (ParseException ex) {
			return new Answer(400, "{\"error\":\"invalid_grant\"}");
		}
	}

	private static String token(RSAKey key, String issuer, String audience, long userId, String username,
			Duration lifetime, String... roles) {
		Instant now = Instant.now();
		var claims = new JWTClaimsSet.Builder().issuer(issuer).audience(audience).subject(Long.toString(userId))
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
		FakeUserService fakeUserService(@Value("${spring.application.name}") String testedService) throws IOException {
			return new FakeUserService(testedService);
		}

		@Bean
		DynamicPropertyRegistrar fakeUserServiceProperties(FakeUserService fake) {
			return registry -> {
				registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
						() -> fake.url() + "/.well-known/jwks.json");
				registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
				registry.add("app.security.token-uri", () -> fake.url() + "/token");
				registry.add("spring.cloud.discovery.client.simple.instances.user-service[0].uri", fake::url);
			};
		}

	}

}
