package com.microservices.common.security;

import java.time.Duration;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;

import org.springframework.http.MediaType;
import org.springframework.util.Assert;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * Swaps the caller's token, which only works at this service, for one that the service we
 * want to call accepts. The user service issues it. Tokens are kept until shortly before they expire.
 */
class ServiceTokens {

	private static final Duration MARGIN = Duration.ofSeconds(10);

	private record Key(String callersToken, String service) {
	}

	private record Token(@JsonProperty("access_token") String value, @JsonProperty("expires_in") long seconds) {

		Duration timeToKeep() {
			Duration time = Duration.ofSeconds(seconds).minus(MARGIN);
			return time.isNegative() ? Duration.ZERO : time;
		}

	}

	private final Cache<Key, Token> tokens = Caffeine.newBuilder().maximumSize(10_000)
			.expireAfter(Expiry.creating((Key key, Token token) -> token.timeToKeep())).build();

	private final RestClient client;

	private final String thisService;

	private final ServiceSecurityProperties properties;

	ServiceTokens(RestClient.Builder client, String thisService, ServiceSecurityProperties properties) {
		Assert.hasText(properties.tokenUri(), "Set app.security.token-uri, so that this service can call others");
		Assert.hasText(properties.serviceSecret(), "Set app.security.service-secret, so that this service can call others");
		this.client = client.build();
		this.thisService = thisService;
		this.properties = properties;
	}

	String exchange(String callersToken, String service) {
		return tokens.get(new Key(callersToken, service), this::request).value();
	}

	private Token request(Key key) {
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("grant_type", "urn:ietf:params:oauth:grant-type:token-exchange");
		form.add("client_id", thisService);
		form.add("client_secret", properties.serviceSecret());
		form.add("subject_token", key.callersToken());
		form.add("subject_token_type", "urn:ietf:params:oauth:token-type:access_token");
		form.add("audience", key.service());
		return client.post().uri(properties.tokenUri()).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
				.retrieve().body(Token.class);
	}

}
