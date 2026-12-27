package com.microservices.templateservice;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

/** Calls the user service. The caller's token is sent along automatically. */
@FeignClient(name = "user-service")
interface UserServiceClient {

	record Account(Long id, String name, String username) {
	}

	@GetMapping("/user/me")
	Account me();

}
