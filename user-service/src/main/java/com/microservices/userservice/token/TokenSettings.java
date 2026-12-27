package com.microservices.userservice.token;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.Resource;

/**
 * @param issuer written into every token, and checked by every service
 * @param lifetime how long a token is valid
 * @param privateKeyLocation a PKCS#8 PEM file, such as file:/run/secrets/jwt.pem. Without
 * one, a new key is made at every start.
 */
@ConfigurationProperties("app.token")
public record TokenSettings(String issuer, Duration lifetime, Resource privateKeyLocation) {
}
