package com.microservices.userservice.account;

import java.util.Set;

import com.microservices.common.security.CurrentUserId;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/user")
class UserController {

	record StatusChange(@NotNull Status status) {
	}

	record RolesChange(@NotEmpty Set<Role> roles) {
	}

	private final AccountService accounts;

	UserController(AccountService accounts) {
		this.accounts = accounts;
	}

	@GetMapping("/me")
	AccountDetails me(@CurrentUserId Long userId) {
		return AccountDetails.of(accounts.find(userId));
	}

	@GetMapping("/{id}")
	UserSummary user(@PathVariable Long id) {
		return UserSummary.of(accounts.find(id));
	}

	@GetMapping
	@PreAuthorize("hasRole('ADMIN')")
	PagedModel<AccountDetails> users(Pageable page) {
		return new PagedModel<>(accounts.list(page));
	}

	/** Takes effect the next time the user signs in. A token they already have works until it expires. */
	@PutMapping("/{id}/status")
	@PreAuthorize("hasRole('ADMIN')")
	AccountDetails changeStatus(@PathVariable Long id, @Valid @RequestBody StatusChange change) {
		return accounts.changeStatus(id, change.status());
	}

	/** Takes effect the next time the user signs in. */
	@PutMapping("/{id}/roles")
	@PreAuthorize("hasRole('ADMIN')")
	AccountDetails changeRoles(@PathVariable Long id, @Valid @RequestBody RolesChange change) {
		return accounts.changeRoles(id, change.roles());
	}

}
