package com.microservices.templateservice.note;

import com.microservices.common.audit.UserDateAudit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "notes")
public class Note extends UserDateAudit {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private String title;

	@Column(nullable = false)
	private String body;

	protected Note() {
	}

	public Note(String title, String body) {
		change(title, body);
	}

	/** For a note that is not made in a request, so that nobody is signed in. */
	Note(String title, String body, Long authorId) {
		this(title, body);
		changedBy(authorId);
	}

	public void change(String title, String body) {
		this.title = title;
		this.body = body;
	}

	public boolean wasWrittenBy(Long userId) {
		return userId.equals(getCreatedBy());
	}

	public Long getId() {
		return id;
	}

	public String getTitle() {
		return title;
	}

	public String getBody() {
		return body;
	}

}
