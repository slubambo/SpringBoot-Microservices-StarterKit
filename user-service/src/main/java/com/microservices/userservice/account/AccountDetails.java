package com.microservices.userservice.account;

import java.util.Set;

/** An account, without the password. For the owner and for admins. */
public record AccountDetails(Long id, String name, String username, String email, boolean emailConfirmed,
		Status status, Set<Role> roles) {

	static AccountDetails of(User user) {
		return new AccountDetails(user.getId(), user.getName(), user.getUsername(), user.getEmail(),
				user.isEmailConfirmed(), user.getStatus(), Set.copyOf(user.getRoles()));
	}

}
