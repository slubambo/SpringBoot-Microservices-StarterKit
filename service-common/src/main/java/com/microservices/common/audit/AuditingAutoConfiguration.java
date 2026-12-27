package com.microservices.common.audit;

import java.util.Optional;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Fills in the columns of {@link DateAudit} and {@link UserDateAudit}. */
@AutoConfiguration
@ConditionalOnClass(AuditingEntityListener.class)
@EnableJpaAuditing
public class AuditingAutoConfiguration {

	@Bean
	AuditorAware<Long> auditor() {
		return () -> SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken caller
				? Optional.of(Long.valueOf(caller.getToken().getSubject()))
				: Optional.empty();
	}

}
