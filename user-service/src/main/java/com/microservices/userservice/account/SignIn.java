package com.microservices.userservice.account;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * One time that a user signed in, on one device. It lasts until they sign out, their account
 * is suspended, or it expires. Every access token belongs to one, and stops working with it.
 */
@Entity
@Table(name = "sign_ins")
class SignIn {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@ManyToOne(optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(nullable = false)
	private Instant expiresAt;

	protected SignIn() {
	}

	SignIn(User user, Instant expiresAt) {
		this.user = user;
		this.expiresAt = expiresAt;
	}

	UUID getId() {
		return id;
	}

	User getUser() {
		return user;
	}

}
