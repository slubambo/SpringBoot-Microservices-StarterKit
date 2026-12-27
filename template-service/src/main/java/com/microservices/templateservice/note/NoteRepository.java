package com.microservices.templateservice.note;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

interface NoteRepository extends JpaRepository<Note, Long> {

	Page<Note> findByCreatedBy(Long userId, Pageable page);

}
