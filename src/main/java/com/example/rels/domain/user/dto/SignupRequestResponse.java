package com.example.rels.domain.user.dto;

import java.time.LocalDateTime;

import com.example.rels.domain.user.entity.UserEntity;

/** 학생회가 보는 구글·카카오 가입 신청. email은 카카오면 비어 있다. */
public record SignupRequestResponse(
		Long userId,
		String name,
		String userType,
		String provider,
		String email,
		String status,
		LocalDateTime requestedAt,
		String rejectionReason
) {

	public static SignupRequestResponse from(UserEntity user) {
		return new SignupRequestResponse(
				user.getId(),
				user.getName(),
				user.getUserType().name(),
				user.getOauthProvider().name(),
				user.getEmail(),
				user.getSignupStatus().name(),
				user.getSignupRequestedAt(),
				user.getSignupRejectionReason());
	}
}
