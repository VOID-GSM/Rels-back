package com.example.rels.domain.lecture.dto.request;

import java.util.List;

import com.example.rels.domain.lecture.entity.SurveyQuestionType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 강연 생성·수정 때 함께 보내는 질문 하나.
 * questionId가 있으면 그 질문을 고치고, 없으면 새로 만든다. 목록에서 빠진 기존 질문은 지운다.
 */
public record SurveyQuestionRequest(
		Long questionId,
		@NotNull SurveyQuestionType type,
		@NotBlank @Size(max = 100) String title,
		List<@NotBlank @Size(max = 100) String> options,
		@Size(max = 30) String minLabel,
		@Size(max = 30) String maxLabel
) {
}
