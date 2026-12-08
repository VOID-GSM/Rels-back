package com.example.rels.domain.lecture.dto.response;

import java.time.LocalDateTime;

import com.example.rels.domain.lecture.entity.LecturePreQuestionEntity;

/** 사전질문 응답. 익명이라 작성자 정보는 담지 않는다. */
public record PreQuestionResponse(
		Long preQuestionId,
		String content,
		LocalDateTime createdAt,
		LocalDateTime updatedAt
) {

	public static PreQuestionResponse from(LecturePreQuestionEntity preQuestion) {
		return new PreQuestionResponse(
				preQuestion.getId(),
				preQuestion.getContent(),
				preQuestion.getCreatedAt(),
				preQuestion.getUpdatedAt());
	}
}
