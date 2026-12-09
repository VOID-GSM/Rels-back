package com.example.rels.domain.lecture.dto.response;

import java.util.List;

import com.example.rels.domain.lecture.entity.LectureSurveyAnswerEntity;

public record SurveyAnswerResponse(
		Long questionId,
		List<String> selectedOptions,
		Integer score,
		String text
) {

	public static SurveyAnswerResponse from(LectureSurveyAnswerEntity answer) {
		return new SurveyAnswerResponse(
				answer.getQuestion().getId(),
				answer.getSelectedOptions(),
				answer.getScore(),
				answer.getTextAnswer());
	}
}
