package com.example.rels.global.discord;

/** 디스코드 봇(/events)으로 보내는 알림 종류. 봇 notifier.py의 이름과 같아야 한다. */
public enum DiscordEventType {
	LECTURE_SUBMITTED,   // 강의 개설(접수)       → 학생회 채널
	LECTURE_APPROVED,    // 학생회 승인           → 공개 채널
	APPLICATION_OPENED,  // 신청 시작 시각 도달   → 공개 채널
	LECTURE_CONFIRMED,   // 10명 도달(개설 확정)  → 공개 채널
	APPLICATION_CLOSED,  // 신청 마감 + 개설 확정 → 담당 선생님 DM(명단)
	LECTURE_REMINDER,    // 강의 당일 참여 안내   → 공개 채널 + 신청자 태그
	LECTURE_ENDED,       // 강의 종료             → 연사 DM(소감 요청)
	NOTICE_CREATED,      // 공지 등록             → 공개 채널
	APPROVAL_REMINDER,   // 정규 릴스 승인 마감 전 미처리 강연 재알림(목 12시~) → 학생회 채널
	LECTURE_NOT_OPENED,  // 승인 마감까지 승인되지 않아 그 주 미개설 → 연사 DM
	ADDITIONAL_RECRUITMENT_OPENED, // 1차 인원 공지 + 추가 모집 오픈(월 16:20) → 공개 채널
	ADDITIONAL_RECRUITMENT_CLOSED, // 추가 모집 마감 + 2차 명단(추가·빠진 인원) → 담당 선생님 DM
	PRIVATE_LECTURE_OPENED         // 사설 강연 개설 → 공개 채널(선택한 중점 학년만 태그, 없으면 태그 없음)
}
