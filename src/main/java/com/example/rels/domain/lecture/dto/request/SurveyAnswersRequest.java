package com.example.rels.domain.lecture.dto.request;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record SurveyAnswersRequest(
		@NotNull List<@Valid @NotNull SurveyAnswerRequest> answers
) {
}
