package com.microservices.userservice.account;

import java.time.Instant;
import java.util.UUID;

/**
 * Tells other services that there is a new user. It has no name or email, because events are
 * kept for a while and read by many. A service that needs those can ask the user service.
 *
 * @param id lets a service notice that it gets the same event twice
 */
public record UserSignedUp(UUID id, Long userId, Instant signedUpAt) {
}
