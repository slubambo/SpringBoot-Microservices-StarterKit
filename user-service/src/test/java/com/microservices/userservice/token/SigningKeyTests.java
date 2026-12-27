package com.microservices.userservice.token;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SigningKeyTests {

	private static final String ISSUER = "https://test.example";

	private final ApplicationContextRunner service = new ApplicationContextRunner()
			.withUserConfiguration(TokenConfiguration.class, Settings.class)
			.withPropertyValues("app.token.issuer=" + ISSUER, "app.token.lifetime=1h",
					"spring.application.name=user-service");

	@Test
	void withAPermanentKeyTokensSurviveARestart(@TempDir Path folder) throws Exception {
		ApplicationContextRunner withKey = service
				.withPropertyValues("app.token.private-key-location=file:" + newKeyIn(folder));

		String token = tokenFrom(withKey);

		withKey.run(restarted -> assertThat(restarted.getBean(JwtDecoder.class).decode(token).getSubject())
				.isEqualTo("7"));
	}

	@Test
	void withoutAKeyTokensStopWorkingAfterARestart() {
		String token = tokenFrom(service);

		service.run(restarted -> assertThatThrownBy(() -> restarted.getBean(JwtDecoder.class).decode(token))
				.isInstanceOf(JwtException.class));
	}

	private static String tokenFrom(ApplicationContextRunner service) {
		String[] token = new String[1];
		service.run(running -> token[0] = running.getBean(JwtEncoder.class)
				.encode(JwtEncoderParameters.from(JwtClaimsSet.builder().issuer(ISSUER).subject("7").audience(List.of("user-service")).build()))
				.getTokenValue());
		return token[0];
	}

	/** The same format as the openssl command in docs/security.md. */
	private static Path newKeyIn(Path folder) throws NoSuchAlgorithmException, IOException {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		String encoded = Base64.getMimeEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded());
		return Files.writeString(folder.resolve("jwt.pem"),
				"-----BEGIN PRIVATE KEY-----\n" + encoded + "\n-----END PRIVATE KEY-----\n");
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(TokenSettings.class)
	static class Settings {
	}

}
