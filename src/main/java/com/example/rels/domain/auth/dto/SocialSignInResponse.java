package com.example.rels.domain.auth.dto;

/**
 * 구글·카카오 로그인·가입 신청 응답. status에 따라 채워지는 칸이 다르다.
 * SIGNED_IN: 토큰과 사용자 정보 / SIGNUP_REQUIRED: signupToken, suggestedName
 * REJECTED: signupToken, suggestedName, rejectionReason / PENDING: 없음
 */
public record SocialSignInResponse(
		SocialSignInStatus status,
		String accessToken,
		String refreshToken,
		Long userId,
		String email,
		String name,
		String studentNumber,
		String role,
		String userType,
		String signupToken,
		String suggestedName,
		String rejectionReason
) {

	public static SocialSignInResponse signedIn(OAuthSignInResponse tokens) {
		return new SocialSignInResponse(SocialSignInStatus.SIGNED_IN, tokens.accessToken(), tokens.refreshToken(),
				tokens.userId(), tokens.email(), tokens.name(), tokens.studentNumber(), tokens.role(), tokens.userType(),
				null, null, null);
	}

	public static SocialSignInResponse signupRequired(String signupToken, String suggestedName) {
		return new SocialSignInResponse(SocialSignInStatus.SIGNUP_REQUIRED, null, null, null, null, null, null, null,
				null, signupToken, suggestedName, null);
	}

	public static SocialSignInResponse rejected(String signupToken, String suggestedName, String rejectionReason) {
		return new SocialSignInResponse(SocialSignInStatus.REJECTED, null, null, null, null, null, null, null,
				null, signupToken, suggestedName, rejectionReason);
	}

	public static SocialSignInResponse pending() {
		return new SocialSignInResponse(SocialSignInStatus.PENDING, null, null, null, null, null, null, null, null,
				null, null, null);
	}
}
