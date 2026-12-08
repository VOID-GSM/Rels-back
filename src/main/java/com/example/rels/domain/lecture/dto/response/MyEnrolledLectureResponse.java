package com.example.rels.domain.lecture.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.time.LocalTime;

public record MyEnrolledLectureResponse(
		Long lectureId,
		String title,
		String lectureStatus,
		String enrollmentStatus,
		String creatorName,
		String creatorStudentNumber,
		String lectureLocation,
		LocalDate lectureDate,
		LocalTime lectureTime,
		LocalDateTime applicationDeadline,
		LocalDateTime requestedAt,
		int durationMinutes,
		LocalDateTime lectureEndDateTime,
		List<Integer> targetGrades,
		List<String> tags) {
}

