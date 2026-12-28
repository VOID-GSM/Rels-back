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

public record LectureUpdateRequest(
		@NotBlank @Size(max = 100) String title,
		@NotBlank @Size(max = 800) String description,
		Map<@NotNull @Min(1) @Max(3) Integer, @NotNull @Min(0) Integer> capacityByGrade,
		Integer totalCapacity,
		// 라이브 전용(liveOnly) 강연이 아니면 필수다(서비스에서 확인).
		@Size(max = 255) String lectureLocation,
		// 특별 강연에서만 쓴다(날짜·시간·마감은 필수). 정규 릴스는 일정이 고정이라 보내도 무시한다.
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
		// 라이브 전용 여부. 비우면(null) 기존 값을 유지한다. 좌석 신청자가 있으면 라이브 전용으로 바꿀 수 없다.
		Boolean liveOnly
) {
}
