package com.microservices.userservice.account;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SignUpRequest(
		@NotBlank @Size(max = 100) String name,
		@NotBlank @Size(min = 3, max = 50) @Pattern(regexp = "[A-Za-z0-9._-]*",
				message = "may contain only letters, digits, dots, dashes and underscores") String username,
		@NotBlank @Size(max = 254) @Email String email,
		@NotBlank @Size(min = 8, max = 64) String password) {
}
