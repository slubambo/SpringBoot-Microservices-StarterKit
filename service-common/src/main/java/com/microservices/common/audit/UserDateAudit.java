package com.microservices.common.audit;

import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.LastModifiedBy;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

/** Also records which user made the change. Needs created_by and updated_by columns. */
@MappedSuperclass
public abstract class UserDateAudit extends DateAudit {

	@CreatedBy
	@Column(updatable = false)
	private Long createdBy;

	@LastModifiedBy
	private Long updatedBy;

	/** Only needed outside a request, for example when reacting to an event. Otherwise the caller is filled in. */
	protected void changedBy(Long userId) {
		if (createdBy == null) {
			createdBy = userId;
		}
		updatedBy = userId;
	}

	public Long getCreatedBy() {
		return createdBy;
	}

	public Long getUpdatedBy() {
		return updatedBy;
	}

}
