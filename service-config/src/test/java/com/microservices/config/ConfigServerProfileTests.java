package com.microservices.config;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConfigServerProfileTests {

	private static final String SETTINGS = """
			{"name": "orders-service", "profiles": ["config-server"], "propertySources": [
				{"name": "settings/application.yml", "source": {"greeting": "from the config server"}}]}""";

	private final List<String> requests = new ArrayList<>();

	private HttpServer configServer;

	@BeforeEach
	void start() throws IOException {
		configServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		configServer.createContext("/", exchange -> {
			requests.add(exchange.getRequestURI().getPath() + " " + exchange.getRequestHeaders().getFirst("Authorization"));
			byte[] body = SETTINGS.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		configServer.start();
	}

	@AfterEach
	void stop() {
		configServer.stop(0);
	}

	@Test
	void withTheProfileSettingsComeFromTheConfigServer() {
		try (var service = startService("--spring.profiles.active=config-server")) {
			assertThat(service.getEnvironment().getProperty("greeting")).isEqualTo("from the config server");
		}
		String login = Base64.getEncoder().encodeToString("services:secret".getBytes(StandardCharsets.UTF_8));
		assertThat(requests).isNotEmpty()
				.allSatisfy(request -> assertThat(request).startsWith("/orders-service/").endsWith("Basic " + login));
	}

	@Test
	void withoutTheProfileNoConfigServerIsNeeded() {
		try (var service = startService()) {
			assertThat(service.getEnvironment().getProperty("greeting")).isEqualTo("from the service itself");
		}
		assertThat(requests).isEmpty();
	}

	/** Better than running with settings that somebody meant to replace. */
	@Test
	void aServiceThatCannotReadItsSettingsDoesNotStart() {
		configServer.stop(0);

		assertThatThrownBy(() -> startService("--spring.profiles.active=config-server").close())
				.hasStackTraceContaining("ConfigClientFailFastException");
	}

	private ConfigurableApplicationContext startService(String... arguments) {
		return new SpringApplicationBuilder(Service.class).web(WebApplicationType.NONE)
				.properties("spring.application.name=orders-service", "greeting=from the service itself",
						"spring.cloud.config.import-check.enabled=false", "CONFIG_SERVER_PASSWORD=secret",
						"CONFIG_SERVER_URL=http://localhost:" + configServer.getAddress().getPort())
				.run(arguments);
	}

	@Configuration(proxyBeanMethods = false)
	static class Service {
	}

}
