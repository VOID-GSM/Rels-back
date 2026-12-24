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
		@NotBlank @Size(max = 255) String lectureLocation,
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
		LiveMode liveMode
) {
}