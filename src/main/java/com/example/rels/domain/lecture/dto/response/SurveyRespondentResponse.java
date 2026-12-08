package com.example.rels.domain.lecture.dto.response;

import java.time.LocalDateTime;
import java.util.List;

import com.example.rels.domain.user.entity.UserEntity;

/**
 * 연사·학생회가 보는 청자 한 명의 답변 묶음. 학번이 없으면(선생님·졸업생) null이다.
 * 질문별 집계(인원수, 평균, 분포)는 이 목록으로 화면에서 계산한다.
 */
public record SurveyRespondentResponse(
		String authorName,
		String authorStudentNumber,
		LocalDateTime submittedAt,
		List<SurveyAnswerResponse> answers
) {

	public static SurveyRespondentResponse of(UserEntity user, LocalDateTime submittedAt, List<SurveyAnswerResponse> answers) {
		return new SurveyRespondentResponse(user.getName(), user.getStudentNumber(), submittedAt, answers);
	}
}
