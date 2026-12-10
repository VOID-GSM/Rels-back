package com.example.rels.domain.user.dto;

import com.example.rels.domain.user.entity.SignupStatus;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 가입 승인·거절. status는 APPROVED 또는 REJECTED, 거절 사유는 선택이다. */
public record SignupDecisionRequest(
		@NotNull SignupStatus status,
		@Size(max = 200) String rejectionReason
) {
}
