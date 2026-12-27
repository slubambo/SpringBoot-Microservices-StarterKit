package com.microservices.templateservice;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/template")
class TemplateController {

	private final UserServiceClient users;

	TemplateController(UserServiceClient users) {
		this.users = users;
	}

	/** Shows a call to another service on behalf of the signed-in user. */
	@GetMapping("/whoami")
	UserServiceClient.Account whoami() {
		return users.me();
	}

}
