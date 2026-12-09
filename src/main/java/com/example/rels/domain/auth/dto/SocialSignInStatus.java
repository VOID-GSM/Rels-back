package com.example.rels.domain.auth.dto;

/** 구글·카카오 로그인 결과. */
public enum SocialSignInStatus {
	/** 승인된 사용자. 토큰을 준다. */
	SIGNED_IN,
	/** 처음 온 사람. signupToken으로 가입 신청한다. */
	SIGNUP_REQUIRED,
	/** 승인 대기 중. 토큰을 주지 않는다. */
	PENDING,
	/** 거절됨. signupToken으로 다시 신청할 수 있다. */
	REJECTED
}
