package com.example.rels.domain.auth.dto;

import com.example.rels.domain.user.entity.UserType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 구글·카카오 가입 신청. 구분은 선생님(TEACHER) 또는 졸업생(GRADUATE)만 받는다. */
public record SignupRequest(
		@NotBlank String signupToken,
		@NotNull UserType userType,
		@NotBlank @Size(max = 20) String name
) {
}
