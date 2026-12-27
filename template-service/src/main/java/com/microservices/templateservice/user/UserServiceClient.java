package com.microservices.templateservice.user;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Calls the user service. The caller's token is sent along automatically. When the user
 * service fails or is slow, {@link Unavailable} answers instead, so this service keeps working.
 */
@FeignClient(name = "user-service", fallback = UserServiceClient.Unavailable.class)
public interface UserServiceClient {

	record UserSummary(Long id, String name, String username) {
	}

	@GetMapping("/user/{id}")
	UserSummary find(@PathVariable Long id);

	@Component
	class Unavailable implements UserServiceClient {

		@Override
		public UserSummary find(Long id) {
			return new UserSummary(id, null, null);
		}

	}

}
