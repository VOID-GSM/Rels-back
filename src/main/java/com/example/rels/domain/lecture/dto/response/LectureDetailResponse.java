package com.example.rels.domain.lecture.dto.response;


import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Map;
import java.util.List;



public record LectureDetailResponse(
		Long lectureId,
		String title,
		String description,
		Long creatorId,
		String creatorName,
		String creatorStudentNumber,
		List<LectureSpeakerResponse> speakers,
		String lectureStatus,
		String approvalStatus,
		String rejectionReason,
		long enrolledCount,
		long waitingCount,
		String myEnrollmentStatus,
		String lectureLocation,
		LocalDate lectureDate,
		LocalTime lectureTime,
		LocalDateTime applicationDeadline,
		LocalDateTime applicationOpenAt,
		LocalDateTime createdAt,
		LocalDateTime approvedAt,
		Map<Integer, Integer> capacityByGrade,
		Integer totalCapacity,
		int durationMinutes,
		LocalDateTime lectureEndDateTime,
		List<Integer> targetGrades,
		List<String> tags,
		boolean preQuestionEnabled,
		List<LectureMaterialResponse> materials,
		List<SurveyQuestionResponse> surveyQuestions,
		String liveMode,
		long liveApplicantCount,
		boolean myLiveApplied,
		// REGULAR(정규 릴스) 또는 SPECIAL(특별 강연). 아래 세 시각은 정규 릴스만 있고 특별 강연은 null이다.
		String lectureType,
		LocalDateTime approvalDeadline,
		LocalDateTime additionalOpenAt,
		LocalDateTime additionalDeadline
) {
}

