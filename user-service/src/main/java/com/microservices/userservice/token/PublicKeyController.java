package com.microservices.userservice.token;

import java.util.Map;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Publishes the key that the gateway and the other services use to check tokens. */
@RestController
class PublicKeyController {

	private final JWKSet publicKeys;

	PublicKeyController(RSAKey signingKey) {
		this.publicKeys = new JWKSet(signingKey.toPublicJWK());
	}

	@GetMapping("/.well-known/jwks.json")
	Map<String, Object> publicKeys() {
		return publicKeys.toJSONObject();
	}

}
