package com.microservices.test;

import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;

/** Sends requests in tests. */
public final class Requests {

	private Requests() {
	}

	/**
	 * @param token the access token to send, or null for none
	 * @param body sent as JSON, or null for none
	 */
	public static ResponseSpec send(RestTestClient client, HttpMethod method, String uri, String token, Object body) {
		var request = client.method(method).uri(uri);
		if (token != null) {
			request.headers(headers -> headers.setBearerAuth(token));
		}
		return (body == null ? request : request.body(body)).exchange();
	}

}
