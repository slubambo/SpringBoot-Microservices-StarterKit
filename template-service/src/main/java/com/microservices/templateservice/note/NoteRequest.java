package com.microservices.templateservice.note;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

record NoteRequest(@NotBlank @Size(max = 200) String title, @NotNull @Size(max = 10_000) String body) {
}
