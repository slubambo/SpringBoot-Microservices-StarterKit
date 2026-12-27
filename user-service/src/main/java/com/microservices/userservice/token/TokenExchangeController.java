package com.microservices.userservice.token;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Map;

import com.microservices.userservice.account.AccountService;
import com.microservices.userservice.account.User;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.RSAKey;
import io.swagger.v3.oas.annotations.Hidden;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Swaps a caller's token for one that another service accepts. The gateway does this for each
 * service it sends a request to, and services do it when they call each other. It follows
 * OAuth 2.0 Token Exchange, RFC 8693. The gateway has no route to it, so clients cannot use it.
 *
 * <p>This is also where someone who signed out or was suspended is stopped, and where changed
 * roles take effect. That works because the gateway asks again every minute.
 */
@Hidden
@RestController
class TokenExchangeController {

	private static final String TOKEN_EXCHANGE = "urn:ietf:params:oauth:grant-type:token-exchange";

	private static final String ACCESS_TOKEN = "urn:ietf:params:oauth:token-type:access_token";

	private final AccountService accounts;

	private final TokenService tokens;

	private final TokenSettings settings;

	/** Unlike the decoder that protects this service, it accepts tokens for any service. */
	private final JwtDecoder anyToken;

	TokenExchangeController(AccountService accounts, TokenService tokens, TokenSettings settings, RSAKey signingKey)
			throws JOSEException {
		this.accounts = accounts;
		this.tokens = tokens;
		this.settings = settings;
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(signingKey.toRSAPublicKey()).build();
		// No allowance for clocks that differ, because this service issued the token itself
		decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(new JwtTimestampValidator(Duration.ZERO),
				new JwtIssuerValidator(settings.issuer())));
		this.anyToken = decoder;
	}

	/**
	 * @param client the service that asks
	 * @param subjectToken the token that service received from the caller
	 * @param audience the service it wants to call
	 */
	@PostMapping(path = "/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
	ResponseEntity<Map<String, Object>> exchange(@RequestParam("grant_type") String grantType,
			@RequestParam("client_id") String client, @RequestParam("client_secret") String secret,
			@RequestParam("subject_token") String subjectToken, @RequestParam("audience") String audience) {
		TokenSettings.Service service = settings.services().get(client);
		if (service == null || !same(service.secret(), secret)) {
			return refuse(HttpStatus.UNAUTHORIZED, "invalid_client", "Unknown service, or the wrong secret.");
		}
		if (!TOKEN_EXCHANGE.equals(grantType)) {
			return refuse(HttpStatus.BAD_REQUEST, "unsupported_grant_type", "Only token exchange is supported.");
		}
		if (!service.mayCall(audience)) {
			return refuse(HttpStatus.BAD_REQUEST, "invalid_target", client + " may not call " + audience + ".");
		}
		Jwt callersToken;
		try {
			callersToken = anyToken.decode(subjectToken);
		}
		catch (JwtException ex) {
			return refuse(HttpStatus.BAD_REQUEST, "invalid_grant", "The caller's token is not valid.");
		}
		// Otherwise a token that leaked from one service could be used through another
		if (callersToken.getAudience() == null || !callersToken.getAudience().contains(client)) {
			return refuse(HttpStatus.BAD_REQUEST, "invalid_grant", "The caller's token is not meant for " + client + ".");
		}
		User user = accounts.whoIsSignedIn(TokenService.signInOf(callersToken)).orElse(null);
		if (user == null) {
			return refuse(HttpStatus.BAD_REQUEST, "invalid_grant", "The caller is no longer signed in.");
		}
		TokenService.Token token = tokens.issueForService(user, callersToken, audience);
		return ResponseEntity.ok(Map.of("access_token", token.value(), "issued_token_type", ACCESS_TOKEN,
				"token_type", "Bearer", "expires_in", token.lifetime().toSeconds()));
	}

	private static boolean same(String expected, String actual) {
		return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
	}

	private static ResponseEntity<Map<String, Object>> refuse(HttpStatus status, String error, String description) {
		return ResponseEntity.status(status).body(Map.of("error", error, "error_description", description));
	}

}
