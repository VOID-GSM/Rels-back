package com.example.rels.domain.lecture.dto.response;

import java.time.LocalDateTime;

import com.example.rels.domain.lecture.entity.LecturePreQuestionEntity;
import com.example.rels.domain.user.entity.UserEntity;

/** 사전질문 응답. 작성자 이름과 학번을 따로 준다. 학번이 없으면(선생님·졸업생) null이다. */
public record PreQuestionResponse(
		Long preQuestionId,
		String authorName,
		String authorStudentNumber,
		String content,
		LocalDateTime createdAt,
		LocalDateTime updatedAt
) {

	public static PreQuestionResponse from(LecturePreQuestionEntity preQuestion) {
		UserEntity author = preQuestion.getAuthor();
		return new PreQuestionResponse(
				preQuestion.getId(),
				author == null ? null : author.getName(),
				author == null ? null : author.getStudentNumber(),
				preQuestion.getContent(),
				preQuestion.getCreatedAt(),
				preQuestion.getUpdatedAt());
	}
}
