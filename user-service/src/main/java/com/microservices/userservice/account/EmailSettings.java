package com.microservices.userservice.account;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param from the address that emails come from
 * @param webAppUrl where the web app is that has the pages which the links lead to
 * @param confirmationRequired whether users must confirm their email address before they can sign in
 * @param passwordLinkLifetime how long a link to choose a new password works
 * @param confirmationLinkLifetime how long a link to confirm an email address works
 */
@ConfigurationProperties("app.email")
record EmailSettings(String from, String webAppUrl, boolean confirmationRequired, Duration passwordLinkLifetime,
		Duration confirmationLinkLifetime) {
}
