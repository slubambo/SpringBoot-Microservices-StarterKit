package com.microservices.common.web;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Answers requests to sort by a field that does not exist. Apart from {@link ApiErrors}, for services without a database. */
@RestControllerAdvice
@ConditionalOnClass(PropertyReferenceException.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class SortErrors {

	@ExceptionHandler
	ProblemDetail unknownSortField(PropertyReferenceException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
				"Cannot sort by '" + ex.getPropertyName() + "'.");
	}

}
