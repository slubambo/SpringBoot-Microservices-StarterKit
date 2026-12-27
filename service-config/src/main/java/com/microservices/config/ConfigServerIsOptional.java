package com.microservices.config;

import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Lets a service start without a config server. Spring Cloud otherwise refuses to start any
 * service that could use one but does not, which is every service while the "config-server"
 * profile is off.
 */
class ConfigServerIsOptional implements EnvironmentPostProcessor, Ordered {

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
		environment.getPropertySources().addLast(new MapPropertySource("service-config",
				Map.of("spring.cloud.config.import-check.enabled", "false")));
	}

	/** After the settings of the service are read, and before Spring Cloud looks at this one. */
	@Override
	public int getOrder() {
		return ConfigDataEnvironmentPostProcessor.ORDER + 1;
	}

}
