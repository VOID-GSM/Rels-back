package com.example.rels.domain.lecture.dto.request;

import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 질문 하나에 대한 답. 질문 형식에 맞는 칸만 채운다. 비워 두면 답하지 않은 것으로 본다. */
public record SurveyAnswerRequest(
		@NotNull Long questionId,
		List<@NotNull String> selectedOptions,
		Integer score,
		@Size(max = 500) String text
) {
}
