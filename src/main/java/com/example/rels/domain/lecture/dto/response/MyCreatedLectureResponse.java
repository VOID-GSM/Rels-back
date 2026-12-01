package com.example.rels.domain.lecture.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

public record MyCreatedLectureResponse(
		Long lectureId,
		String title,
		boolean creator,
		String lectureStatus,
		String approvalStatus,
		String rejectionReason,
		String lectureLocation,
		LocalDate lectureDate,
		LocalTime lectureTime,
		LocalDateTime applicationDeadline,
		LocalDateTime createdAt,
		int durationMinutes,
		LocalDateTime lectureEndDateTime) {
}

