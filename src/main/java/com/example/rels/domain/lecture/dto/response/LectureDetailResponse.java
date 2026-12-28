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
		LocalDateTime additionalDeadline,
		// 신청 단계: BEFORE_OPEN / FIRST / LOCKED / ADDITIONAL / CLOSED
		String applicationPhase,
		// 개설 확정 여부. 한 번 확정되면 인원이 줄어도 true다.
		boolean confirmed,
		// 라이브 전용 강연이면 true. 좌석 신청 없이 라이브 신청만 받는다.
		boolean liveOnly,
		// 사설 강연에서 내 라이브 신청이 개설자 수락을 기다리는 중이면 true. 수락되면 myLiveApplied가 true가 된다.
		boolean myLiveRequested
) {
}

