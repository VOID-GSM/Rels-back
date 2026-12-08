package com.example.rels.domain.lecture.dto.response;

import java.time.LocalDateTime;

import com.example.rels.domain.lecture.entity.LecturePreQuestionEntity;
import com.example.rels.domain.user.entity.UserEntity;

/** 사전질문 응답. 작성자는 "1213 이다원"처럼 보여 준다. 학번이 없으면(선생님·졸업생) 이름만 보여 준다. */
public record PreQuestionResponse(
		Long preQuestionId,
		String authorName,
		String content,
		LocalDateTime createdAt,
		LocalDateTime updatedAt
) {

	public static PreQuestionResponse from(LecturePreQuestionEntity preQuestion) {
		return new PreQuestionResponse(
				preQuestion.getId(),
				displayName(preQuestion.getAuthor()),
				preQuestion.getContent(),
				preQuestion.getCreatedAt(),
				preQuestion.getUpdatedAt());
	}

	private static String displayName(UserEntity author) {
		if (author == null) {
			return null;
		}
		String studentNumber = author.getStudentNumber();
		if (studentNumber == null || studentNumber.isBlank()) {
			return author.getName();
		}
		return studentNumber + " " + author.getName();
	}
}
