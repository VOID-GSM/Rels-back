package com.example.rels.domain.lecture.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.validation.Valid;

import com.example.rels.domain.lecture.entity.LiveMode;

public record LectureCreateRequest(
		@NotBlank @Size(max = 100) String title,
		@NotBlank @Size(max = 800) String description,
		Map<@NotNull @Min(1) @Max(3) Integer, @NotNull @Min(0) Integer> capacityByGrade,
		Integer totalCapacity,
		// 라이브 전용(liveOnly) 강연이 아니면 필수다(서비스에서 확인).
		@Size(max = 255) String lectureLocation,
		// 아래 네 값과 durationMinutes는 학생회가 여는 특별 강연에서만 쓴다(날짜·시간·마감은 필수).
		// 연사가 여는 정규 릴스는 주간 고정 일정으로 자동으로 정해져서 보내도 무시한다.
		LocalDate lectureDate,
		LocalTime lectureTime,
		LocalDateTime applicationDeadline,
		LocalDateTime applicationOpenAt,
		Set<@NotNull Long> speakerIds,
		Integer durationMinutes,
		Set<@NotNull @Min(1) @Max(3) Integer> targetGrades,
		List<String> tags,
		Boolean preQuestionEnabled,
		List<@Valid @NotNull SurveyQuestionRequest> surveyQuestions,
		LiveMode liveMode,
		// 라이브로만 하는 강연이면 true. 장소·정원 없이 라이브 신청만 받는다. 비우면 false.
		Boolean liveOnly,
		// 사설 강연이면 true. 누구나 승인 없이 열고, 일정(날짜·시간·신청 시작·마감)은 직접 정하며 신청은 개설자가 수락한다.
		Boolean privateLecture
) {
}