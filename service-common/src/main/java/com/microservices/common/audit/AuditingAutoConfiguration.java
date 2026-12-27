package com.microservices.common.audit;

import com.microservices.common.security.Caller;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/** Fills in the columns of {@link DateAudit} and {@link UserDateAudit}. */
@AutoConfiguration
@ConditionalOnClass(AuditingEntityListener.class)
@EnableJpaAuditing
public class AuditingAutoConfiguration {

	@Bean
	AuditorAware<Long> auditor() {
		return () -> Caller.current().map(Caller::id);
	}

}
