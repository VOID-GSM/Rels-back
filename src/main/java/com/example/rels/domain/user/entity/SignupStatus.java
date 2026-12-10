package com.example.rels.domain.user.entity;

/** 구글·카카오 가입 신청 상태. 학생회가 승인해야 로그인할 수 있다. */
public enum SignupStatus {
	PENDING,
	APPROVED,
	REJECTED
}
