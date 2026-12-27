package com.microservices.userservice.account;

public record SignInResponse(String accessToken, String tokenType, long expiresInSeconds, AccountDetails currentUser) {
}
