package com.microservices.common.web;

import com.microservices.common.security.Caller;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;

import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Describes the API for the docs page that the gateway shows. */
@Configuration(proxyBeanMethods = false)
class ApiDocs {

	static {
		// Comes from the token, so it is not something to fill in
		SpringDocUtils.getConfig().addRequestWrapperToIgnore(Caller.class);
	}

	@Bean
	OpenAPI openApi(@Value("${spring.application.name}") String serviceName) {
		return new OpenAPI()
				.info(new Info().title(serviceName).version("v1"))
				// Relative, so that "Try it out" goes to the gateway that served the page
				.addServersItem(new Server().url("/"))
				.components(new Components().addSecuritySchemes("token",
						new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
								.description("The accessToken from POST /auth/sign-in")))
				.addSecurityItem(new SecurityRequirement().addList("token"));
	}

}
