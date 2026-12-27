package com.microservices.templateservice.note;

import com.microservices.common.security.Caller;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** People see and change their own notes. Administrators can read and delete any note, but not rewrite it. */
@Service
@Transactional
class NoteService {

	private final NoteRepository notes;

	NoteService(NoteRepository notes) {
		this.notes = notes;
	}

	Note create(NoteRequest request) {
		return notes.save(new Note(request.title(), request.body()));
	}

	@Transactional(readOnly = true)
	Page<Note> list(Caller caller, Pageable page) {
		return notes.findByCreatedBy(caller.id(), page);
	}

	@Transactional(readOnly = true)
	Note find(Long id, Caller caller) {
		// The same answer for "does not exist" and "not yours", so that nobody can probe for notes
		return notes.findById(id).filter(note -> caller.isAdmin() || note.wasWrittenBy(caller.id())).orElseThrow(
				() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no note " + id + "."));
	}

	Note change(Long id, NoteRequest request, Caller caller) {
		Note note = find(id, caller);
		if (!note.wasWrittenBy(caller.id())) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the author can change a note.");
		}
		note.change(request.title(), request.body());
		return notes.saveAndFlush(note);
	}

	void delete(Long id, Caller caller) {
		notes.delete(find(id, caller));
	}

}
