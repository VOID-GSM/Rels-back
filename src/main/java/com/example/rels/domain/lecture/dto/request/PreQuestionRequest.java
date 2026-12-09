package com.example.rels.domain.lecture.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PreQuestionRequest(
		@NotBlank @Size(max = 200) String content
) {
}
