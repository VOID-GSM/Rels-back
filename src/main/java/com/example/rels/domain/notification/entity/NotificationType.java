package com.example.rels.domain.notification.entity;

/** 웹 알림함 알림 종류. 프론트가 아이콘·문구를 고를 때 쓴다. */
public enum NotificationType {
	/** 학생회: 새 강연 접수 */
	LECTURE_SUBMITTED,
	/** 학생회: 승인 마감(목 16:20) 전 미처리 강연 재알림 */
	APPROVAL_REMINDER,
	/** 연사: 강연 승인 */
	LECTURE_APPROVED,
	/** 연사: 승인 마감까지 승인되지 않아 이번 주 미개설 */
	LECTURE_NOT_OPENED,
	/** 사설 강연 개설자: 신청이 들어옴 */
	PRIVATE_REQUEST_RECEIVED,
	/** 학생: 사설 강연 신청 수락 */
	PRIVATE_REQUEST_ACCEPTED,
	/** 학생: 사설 강연 신청 거절 */
	PRIVATE_REQUEST_REJECTED,
	/** 학생: 좌석 대기에서 확정됨 */
	ENROLLMENT_PROMOTED,
	/** 신청자: 강연 개설 확정 */
	LECTURE_CONFIRMED,
	/** 학생: 추가 모집 오픈 */
	ADDITIONAL_RECRUITMENT_OPENED,
	/** 신청자: 강연 당일 안내 */
	LECTURE_REMINDER
}
