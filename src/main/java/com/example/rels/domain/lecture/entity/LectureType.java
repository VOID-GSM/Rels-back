package com.example.rels.domain.lecture.entity;

/** 강연 종류. 종류에 따라 일정 규칙이 달라진다. */
public enum LectureType {
	/** 연사가 개설한 정규 릴스. 개설은 정해진 요일에만 되고, 승인·신청·강연 시각은 주간 고정 일정으로 자동으로 정해진다. */
	REGULAR,
	/** 학생회가 개설한 특별 강연. 날짜와 신청 기간을 학생회가 직접 정한다(주간 일정 이전 방식). */
	SPECIAL
}
