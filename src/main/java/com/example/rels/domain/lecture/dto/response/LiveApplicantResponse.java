package com.example.rels.domain.lecture.dto.response;

import java.time.LocalDateTime;

/** 라이브 시청자 목록 항목. 좌석이 확정된 학생은 enrolled=true, appliedAt=null로 함께 나온다. */
public record LiveApplicantResponse(
		Long userId,
		String name,
		String studentNumber,
		boolean enrolled,
		LocalDateTime appliedAt
) {
}
