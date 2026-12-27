package com.microservices.userservice.model;

/** What a user may do. In security checks the names are USER and ADMIN, as in hasRole('ADMIN'). */
public enum Role {
	USER, ADMIN
}
