package com.example.rels.domain.lecture.dto.request;

import jakarta.validation.constraints.Future;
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
		@NotNull LocalDate lectureDate,
		@NotNull LocalTime lectureTime,
		@NotNull @Future(message = "신청 마감 시각은 현재보다 미래여야 합니다.") LocalDateTime applicationDeadline,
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