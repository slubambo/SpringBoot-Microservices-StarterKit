package com.microservices.userservice.account;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import com.microservices.common.audit.DateAudit;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
public class User extends DateAudit {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false, unique = true)
	private String username;

	@Column(nullable = false, unique = true)
	private String email;

	/** Whether the user has shown that they can read the emails sent to their address. */
	@Column(nullable = false)
	private boolean emailConfirmed;

	/** The encoded password, never the one the user typed. */
	@Column(nullable = false)
	private String password;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Status status = Status.ACTIVE;

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"))
	@Enumerated(EnumType.STRING)
	@Column(name = "role", nullable = false)
	private Set<Role> roles = new HashSet<>();

	protected User() {
	}

	public User(String name, String username, String email, String encodedPassword, Set<Role> roles) {
		this.name = name;
		this.username = normalise(username);
		this.email = normalise(email);
		this.password = encodedPassword;
		this.roles.addAll(roles);
	}

	/** Usernames and emails are stored in lower case, so that they match however they are typed. */
	public static String normalise(String usernameOrEmail) {
		return usernameOrEmail.strip().toLowerCase(Locale.ROOT);
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getUsername() {
		return username;
	}

	public String getEmail() {
		return email;
	}

	public boolean isEmailConfirmed() {
		return emailConfirmed;
	}

	public void confirmEmail() {
		this.emailConfirmed = true;
	}

	public String getPassword() {
		return password;
	}

	public void setPassword(String encodedPassword) {
		this.password = encodedPassword;
	}

	public Status getStatus() {
		return status;
	}

	public void setStatus(Status status) {
		this.status = status;
	}

	public Set<Role> getRoles() {
		return roles;
	}

	public void setRoles(Set<Role> roles) {
		this.roles.retainAll(roles);
		this.roles.addAll(roles);
	}

}
