package com.microservices.userservice.account;

/** What a user may do. In security checks the names are USER and ADMIN, as in hasRole('ADMIN'). */
public enum Role {
	USER, ADMIN
}
