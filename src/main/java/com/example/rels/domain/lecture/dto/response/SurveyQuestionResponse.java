package com.example.rels.domain.lecture.dto.response;

import java.util.List;

import com.example.rels.domain.lecture.entity.LectureSurveyQuestionEntity;

public record SurveyQuestionResponse(
		Long questionId,
		String type,
		String title,
		List<String> options,
		String minLabel,
		String maxLabel
) {

	public static SurveyQuestionResponse from(LectureSurveyQuestionEntity question) {
		return new SurveyQuestionResponse(
				question.getId(),
				question.getType().name(),
				question.getTitle(),
				question.getOptions(),
				question.getMinLabel(),
				question.getMaxLabel());
	}
}
