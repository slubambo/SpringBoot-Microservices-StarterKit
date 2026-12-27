package com.microservices.configserver;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;

/** Uses the real settings folder of this project. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = "CONFIG_SERVER_PASSWORD=" + ConfigServerTests.PASSWORD)
@AutoConfigureRestTestClient
class ConfigServerTests {

	static final String PASSWORD = "only-for-this-test";

	private static final String SOURCE = "$.propertySources[%d].source['%s']";

	@Autowired
	private RestTestClient client;

	@Test
	void aServiceGetsItsOwnSettingsBeforeTheSharedOnes() {
		get("/template-service/default", PASSWORD).expectStatus().isOk().expectBody()
				.jsonPath(SOURCE.formatted(0, "spring.http.clients.read-timeout")).isEqualTo("2s")
				.jsonPath(SOURCE.formatted(1, "spring.data.web.pageable.max-page-size")).isEqualTo(100);
	}

	@Test
	void aServiceWithoutItsOwnFileGetsTheSharedSettings() {
		get("/user-service/default", PASSWORD).expectStatus().isOk().expectBody()
				.jsonPath("$.propertySources.length()").isEqualTo(1)
				.jsonPath(SOURCE.formatted(0, "spring.data.web.pageable.max-page-size")).isEqualTo(100);
	}

	@Test
	void theSettingsNeedAPasswordButTheHealthCheckDoesNot() {
		get("/template-service/default", null).expectStatus().isUnauthorized();
		get("/template-service/default", "a-guess").expectStatus().isUnauthorized();
		get("/actuator/health", null).expectStatus().isOk().expectBody().jsonPath("$.status").isEqualTo("UP");
	}

	private ResponseSpec get(String path, String password) {
		return client.get().uri(path).headers(headers -> {
			if (password != null) {
				headers.setBasicAuth("services", password);
			}
		}).exchange();
	}

}
