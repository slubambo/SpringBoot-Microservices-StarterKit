package com.microservices.templateservice.note;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonInclude;

/** @param authorName only filled in for a single note, and missing when the user service cannot be reached */
@JsonInclude(JsonInclude.Include.NON_NULL)
record NoteResponse(Long id, String title, String body, Instant createdAt, Instant updatedAt, Long createdBy,
		Long updatedBy, String authorName) {

	static NoteResponse of(Note note) {
		return of(note, null);
	}

	static NoteResponse of(Note note, String authorName) {
		return new NoteResponse(note.getId(), note.getTitle(), note.getBody(), note.getCreatedAt(),
				note.getUpdatedAt(), note.getCreatedBy(), note.getUpdatedBy(), authorName);
	}

}
