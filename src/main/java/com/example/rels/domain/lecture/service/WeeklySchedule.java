package com.example.rels.domain.lecture.service;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 정규 릴스의 주간 고정 일정. 개설 시각을 받아 그 주의 승인 마감부터 강연까지의 시각을 계산한다.
 *
 * 각 시각은 앞 시각 "다음에 오는" 정해진 요일·시각이다(개설 → 승인 마감 → 1차 마감 → 추가 모집 오픈 → 강연).
 * 기본값: 월~수 개설, 목 16:20 승인 마감 겸 1차 신청 오픈, 금 16:20 1차 마감,
 * 월 16:20 추가 모집 오픈, 화 19:30 강연(110분), 추가 모집은 강연 2시간 전에 마감.
 * 요일과 시각은 rels.schedule.* 설정으로 바꿀 수 있다.
 */
@Component
public class WeeklySchedule {

	private final Set<DayOfWeek> creationDays;
	private final WeeklyTime approvalDeadline;
	private final WeeklyTime firstDeadline;
	private final WeeklyTime additionalOpen;
	private final WeeklyTime lectureStart;
	private final int durationMinutes;
	private final Duration additionalCloseBefore;

	public WeeklySchedule(
			@Value("${rels.schedule.creation-days:MONDAY,TUESDAY,WEDNESDAY}") String creationDays,
			@Value("${rels.schedule.approval-deadline:THURSDAY 16:20}") String approvalDeadline,
			@Value("${rels.schedule.first-deadline:FRIDAY 16:20}") String firstDeadline,
			@Value("${rels.schedule.additional-open:MONDAY 16:20}") String additionalOpen,
			@Value("${rels.schedule.lecture-start:TUESDAY 19:30}") String lectureStart,
			@Value("${rels.schedule.duration-minutes:110}") int durationMinutes,
			@Value("${rels.schedule.additional-close-before-minutes:120}") int additionalCloseBeforeMinutes) {
		this.creationDays = parseDays(creationDays);
		this.approvalDeadline = WeeklyTime.parse(approvalDeadline);
		this.firstDeadline = WeeklyTime.parse(firstDeadline);
		this.additionalOpen = WeeklyTime.parse(additionalOpen);
		this.lectureStart = WeeklyTime.parse(lectureStart);
		this.durationMinutes = durationMinutes;
		this.additionalCloseBefore = Duration.ofMinutes(additionalCloseBeforeMinutes);
	}

	public boolean isCreationDay(LocalDateTime now) {
		return creationDays.contains(now.getDayOfWeek());
	}

	/** 오류 문구용 개설 가능 요일. 예: "월, 화, 수" */
	public String creationDaysText() {
		return creationDays.stream()
				.sorted()
				.map(day -> day.getDisplayName(TextStyle.SHORT, Locale.KOREAN))
				.collect(Collectors.joining(", "));
	}

	/** 개설 시각 기준으로 그 주 일정을 계산한다. */
	public WeeklyPlan planFor(LocalDateTime createdAt) {
		LocalDateTime approval = approvalDeadline.nextAfter(createdAt);
		LocalDateTime first = firstDeadline.nextAfter(approval);
		LocalDateTime additionalOpenAt = additionalOpen.nextAfter(first);
		LocalDateTime start = lectureStart.nextAfter(additionalOpenAt);
		LocalDateTime additionalDeadline = start.minus(additionalCloseBefore);
		if (!additionalDeadline.isAfter(additionalOpenAt)) {
			throw new IllegalStateException("추가 모집 마감이 추가 모집 오픈보다 늦어야 합니다. rels.schedule 설정을 확인해 주세요.");
		}
		return new WeeklyPlan(approval, approval, first, additionalOpenAt, additionalDeadline,
				start.toLocalDate(), start.toLocalTime(), durationMinutes);
	}

	/**
	 * 정규 릴스 한 주의 시각들. 1차 신청은 승인 마감 시각에 열린다.
	 */
	public record WeeklyPlan(
			LocalDateTime approvalDeadline,
			LocalDateTime firstOpenAt,
			LocalDateTime firstDeadline,
			LocalDateTime additionalOpenAt,
			LocalDateTime additionalDeadline,
			LocalDate lectureDate,
			LocalTime lectureTime,
			int durationMinutes
	) {
	}

	private static Set<DayOfWeek> parseDays(String value) {
		Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
		Arrays.stream(value.split(","))
				.map(String::trim)
				.filter(day -> !day.isEmpty())
				.map(DayOfWeek::valueOf)
				.forEach(days::add);
		if (days.isEmpty()) {
			throw new IllegalStateException("rels.schedule.creation-days가 비어 있습니다.");
		}
		return days;
	}

	/** "THURSDAY 16:20"처럼 요일과 시각으로 정한 매주 반복 시각. */
	record WeeklyTime(DayOfWeek day, LocalTime time) {

		static WeeklyTime parse(String value) {
			String[] parts = value.trim().split("\\s+");
			if (parts.length != 2) {
				throw new IllegalStateException("주간 일정 설정 형식이 잘못됐습니다(예: THURSDAY 16:20): " + value);
			}
			return new WeeklyTime(DayOfWeek.valueOf(parts[0]), LocalTime.parse(parts[1]));
		}

		/** from보다 뒤에 오는 가장 가까운 이 요일·시각. 같은 시각은 포함하지 않는다. */
		LocalDateTime nextAfter(LocalDateTime from) {
			LocalDateTime candidate = from.toLocalDate().with(TemporalAdjusters.nextOrSame(day)).atTime(time);
			return candidate.isAfter(from) ? candidate : candidate.plusWeeks(1);
		}
	}
}
