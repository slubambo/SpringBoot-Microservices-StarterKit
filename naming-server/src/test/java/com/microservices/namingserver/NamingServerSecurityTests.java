package com.microservices.namingserver;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = "NAMING_SERVER_PASSWORD=" + NamingServerSecurityTests.PASSWORD)
@AutoConfigureRestTestClient
class NamingServerSecurityTests {

	static final String PASSWORD = "only-for-this-test";

	@Autowired
	private RestTestClient client;

	@Test
	void aProgramWithoutThePasswordCannotRegister() {
		register("intruder", null).expectStatus().isUnauthorized();
		register("intruder", "a-guess").expectStatus().isUnauthorized();
		get("/eureka/apps/intruder", PASSWORD).expectStatus().isNotFound();
	}

	@Test
	void aProgramWithoutThePasswordCannotSeeTheServices() {
		for (String path : new String[] { "/", "/eureka/apps", "/eureka/apps/delta", "/actuator" }) {
			get(path, null).expectStatus().isUnauthorized();
		}
	}

	@Test
	void aServiceWithThePasswordCanRegisterAndBeFound() {
		register("orders", PASSWORD).expectStatus().isNoContent();
		get("/eureka/apps/orders", PASSWORD).expectStatus().isOk().expectBody()
				.jsonPath("$.application.instance[0].hostName").isEqualTo("orders.test");
	}

	@Test
	void theHealthCheckNeedsNoPassword() {
		get("/actuator/health", null).expectStatus().isOk().expectBody().jsonPath("$.status").isEqualTo("UP");
	}

	private ResponseSpec register(String service, String password) {
		Map<String, ?> instance = Map.of("instance", Map.of("instanceId", service + "-1", "hostName", service + ".test",
				"app", service, "vipAddress", service, "ipAddr", "192.0.2.1", "status", "UP",
				"dataCenterInfo", Map.of("@class", "com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo", "name", "MyOwn")));
		return client.post().uri("/eureka/apps/" + service).headers(headers -> signIn(headers, password)).body(instance)
				.exchange();
	}

	private ResponseSpec get(String path, String password) {
		return client.get().uri(path).accept(MediaType.APPLICATION_JSON).headers(headers -> signIn(headers, password))
				.exchange();
	}

	private static void signIn(HttpHeaders headers, String password) {
		if (password != null) {
			headers.setBasicAuth("services", password);
		}
	}

}
