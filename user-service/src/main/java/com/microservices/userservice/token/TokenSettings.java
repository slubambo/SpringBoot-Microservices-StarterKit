package com.microservices.userservice.token;

import java.time.Duration;
import java.util.Map;
import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.Resource;
import org.springframework.util.Assert;

/**
 * @param issuer written into every token, and checked by every service
 * @param lifetime how long the token from signing in is valid
 * @param serviceTokenLifetime how long a token for one service is valid
 * @param privateKeyLocation a PKCS#8 PEM file, such as file:/run/secrets/jwt.pem. Without
 * one, a new key is made at every start.
 * @param services the programs that may exchange a caller's token, by name
 */
@ConfigurationProperties("app.token")
public record TokenSettings(String issuer, Duration lifetime, Duration serviceTokenLifetime,
		Resource privateKeyLocation, Map<String, Service> services) {

	public TokenSettings {
		services = services == null ? Map.of() : services;
	}

	/**
	 * @param secret how the program proves that it is this service
	 * @param mayCall the services it can get tokens for, or * for all
	 */
	public record Service(String secret, Set<String> mayCall) {

		public Service {
			Assert.hasText(secret, "Every service in app.token.services needs a secret");
			mayCall = mayCall == null ? Set.of() : mayCall;
		}

		boolean mayCall(String service) {
			return mayCall.contains("*") || mayCall.contains(service);
		}

	}

}
