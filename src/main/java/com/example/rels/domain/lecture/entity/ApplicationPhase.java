package com.example.rels.domain.lecture.entity;

/** 지금 강연이 신청을 받는 단계. 응답에 실어 프론트가 신청 버튼을 정하게 한다. */
public enum ApplicationPhase {
	/** 신청 시작 전 */
	BEFORE_OPEN,
	/** 1차 신청 중(특별 강연은 신청 기간 전체) */
	FIRST,
	/** 정규 릴스의 1차 마감 뒤 추가 모집 전. 신청·취소를 막는다. */
	LOCKED,
	/** 정규 릴스의 추가 모집 중(개설 확정된 강연만) */
	ADDITIONAL,
	/** 신청이 끝남. 정규 릴스가 1차 마감까지 확정되지 않은 경우도 여기다. */
	CLOSED
}
