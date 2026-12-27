package com.microservices.templateservice.note;

import java.net.URI;

import com.microservices.common.security.CurrentUserId;
import com.microservices.templateservice.user.UserServiceClient;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/template/notes")
class NoteController {

	private final NoteService notes;

	private final UserServiceClient users;

	NoteController(NoteService notes, UserServiceClient users) {
		this.notes = notes;
		this.users = users;
	}

	@PostMapping
	ResponseEntity<NoteResponse> create(@Valid @RequestBody NoteRequest request) {
		Note note = notes.create(request);
		return ResponseEntity.created(URI.create("/template/notes/" + note.getId())).body(NoteResponse.of(note));
	}

	@GetMapping
	PagedModel<NoteResponse> list(Pageable page, @CurrentUserId Long userId) {
		return new PagedModel<>(notes.list(userId, page).map(NoteResponse::of));
	}

	@GetMapping("/{id}")
	NoteResponse read(@PathVariable Long id, @CurrentUserId Long userId, HttpServletRequest request) {
		Note note = notes.find(id, userId, request.isUserInRole("ADMIN"));
		return NoteResponse.of(note, users.find(note.getCreatedBy()).name());
	}

	@PutMapping("/{id}")
	NoteResponse change(@PathVariable Long id, @Valid @RequestBody NoteRequest change, @CurrentUserId Long userId,
			HttpServletRequest request) {
		return NoteResponse.of(notes.change(id, change, userId, request.isUserInRole("ADMIN")));
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable Long id, @CurrentUserId Long userId, HttpServletRequest request) {
		notes.delete(id, userId, request.isUserInRole("ADMIN"));
	}

}
