package com.microservices.templateservice.user;

import org.springframework.cloud.client.circuitbreaker.httpservice.HttpServiceFallback;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.registry.ImportHttpServices;

/**
 * Calls the user service. The caller's token is sent along automatically. When the user
 * service fails or is slow, {@link Unavailable} answers instead, so this service keeps working.
 */
public interface UserServiceClient {

	record UserSummary(Long id, String name, String username) {
	}

	@GetExchange("/user/{id}")
	UserSummary find(@PathVariable Long id);

	/** Has a method for each one above, with the same name and parameters. */
	class Unavailable {

		public UserSummary find(Long id) {
			return new UserSummary(id, null, null);
		}

	}

	/** The group is the name under which the other service is registered with the naming server. */
	@Configuration(proxyBeanMethods = false)
	@ImportHttpServices(group = "user-service", types = UserServiceClient.class)
	@HttpServiceFallback(value = Unavailable.class, service = UserServiceClient.class, group = "user-service")
	class Setup {
	}

}
