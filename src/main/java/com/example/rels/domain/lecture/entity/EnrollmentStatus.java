package com.example.rels.domain.lecture.entity;

public enum EnrollmentStatus {
	ENROLLED,
	WAITING,
	REJECTED,
	/** 사설 강연에서 개설자의 수락을 기다리는 신청 */
	REQUESTED
}

