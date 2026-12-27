package com.microservices.userservice.account;

import jakarta.validation.constraints.NotBlank;

public record SignInRequest(@NotBlank String usernameOrEmail, @NotBlank String password) {
}
