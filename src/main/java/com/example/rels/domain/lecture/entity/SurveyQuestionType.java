package com.example.rels.domain.lecture.entity;

/** 연사가 만드는 질문 형식. */
public enum SurveyQuestionType {
	/** 선택지 여러 개 체크 */
	CHECKLIST,
	/** 1점부터 5점 사이 점수 */
	SCORE,
	/** 주관식 */
	TEXT
}
