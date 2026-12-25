package com.example.rels.global.discord;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 봇으로 보내는 알림 한 건. 트랜잭션 안에서 필요한 값을 모두 담아 만들고,
 * 커밋이 끝난 뒤 DiscordEventListener가 봇으로 보낸다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DiscordEvent(
		DiscordEventType type,
		LecturePayload lecture,
		List<Person> roster,
		NoticePayload notice
) {

	public static DiscordEvent ofLecture(DiscordEventType type, LecturePayload lecture) {
		return new DiscordEvent(type, lecture, null, null);
	}

	public static DiscordEvent ofLecture(DiscordEventType type, LecturePayload lecture, List<Person> roster) {
		return new DiscordEvent(type, lecture, roster, null);
	}

	public static DiscordEvent ofNotice(String title, String content) {
		return new DiscordEvent(DiscordEventType.NOTICE_CREATED, null, null, new NoticePayload(title, content));
	}

	public record LecturePayload(
			Long id,
			String title,
			List<Person> speakers,
			List<Integer> targetGrades,
			String location,
			LocalDate lectureDate,
			LocalTime lectureTime,
			LocalDateTime applicationDeadline,
			// 라이브 전용 강연이면 true. 봇은 장소 칸에 "라이브"를 찍는다.
			boolean liveOnly
	) {
	}

	/** 선생님·졸업생 연사는 학번이 없다. 봇이 "None"을 찍지 않게 학번이 없으면 필드를 빼고 보낸다. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Person(String name, String studentNumber) {
	}

	public record NoticePayload(String title, String content) {
	}
}
