package com.microservices.userservice.account;

/** What any signed-in user may see about another user. */
public record UserSummary(Long id, String name, String username) {

	static UserSummary of(User user) {
		return new UserSummary(user.getId(), user.getName(), user.getUsername());
	}

}
