package com.microservices.userservice.account;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface SignInRepository extends JpaRepository<SignIn, UUID> {

	/** Unlike deleteById, this does not fail when the same person signs out twice at the same moment. */
	@Modifying
	@Query("delete from SignIn signIn where signIn.id = :id")
	void end(UUID id);

	@Modifying
	@Query("delete from SignIn signIn where signIn.user.id = :userId")
	void endAll(Long userId);

	@Modifying
	@Query("delete from SignIn signIn where signIn.user.id = :userId and signIn.id <> :signInToKeep")
	void endOthers(Long userId, UUID signInToKeep);

	@Modifying
	@Query("delete from SignIn signIn where signIn.user.id = :userId and signIn.expiresAt < :now")
	void forgetExpired(Long userId, Instant now);

}
