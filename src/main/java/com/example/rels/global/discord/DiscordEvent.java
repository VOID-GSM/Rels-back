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
		/** 현장(좌석 확정) 명단 */
		List<Person> roster,
		NoticePayload notice,
		/** 라이브 신청자 명단 */
		List<Person> liveRoster,
		/** 현장 좌석 확정 인원 */
		Long enrolledCount,
		/** 라이브 신청 인원 */
		Long liveCount,
		/** 여러 강연을 한 번에 알릴 때(승인 마감 재알림) */
		List<LecturePayload> lectures,
		/** 2차 명단에서 1차 명단보다 늘어난 사람. attendance로 현장/라이브를 구분한다. */
		List<Person> added,
		/** 2차 명단에서 1차 명단보다 빠진 사람. attendance로 현장/라이브를 구분한다. */
		List<Person> removed
) {

	public static DiscordEvent ofLecture(DiscordEventType type, LecturePayload lecture) {
		return new DiscordEvent(type, lecture, null, null, null, null, null, null, null, null);
	}

	public static DiscordEvent ofLecture(DiscordEventType type, LecturePayload lecture, List<Person> roster) {
		return new DiscordEvent(type, lecture, roster, null, null, null, null, null, null, null);
	}

	/** 현장·라이브 명단과 인원을 함께 보낸다. 명단이 필요 없으면 roster·liveRoster를 null로 넘긴다. */
	public static DiscordEvent ofRoster(DiscordEventType type, LecturePayload lecture,
										List<Person> roster, List<Person> liveRoster,
										long enrolledCount, long liveCount,
										List<Person> added, List<Person> removed) {
		return new DiscordEvent(type, lecture, roster, null, liveRoster, enrolledCount, liveCount, null, added, removed);
	}

	public static DiscordEvent ofLectures(DiscordEventType type, List<LecturePayload> lectures) {
		return new DiscordEvent(type, null, null, null, null, null, null, lectures, null, null);
	}

	public static DiscordEvent ofNotice(String title, String content) {
		return new DiscordEvent(DiscordEventType.NOTICE_CREATED, null, null, new NoticePayload(title, content),
				null, null, null, null, null, null);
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
	public record Person(String name, String studentNumber, Attendance attendance) {

		public Person(String name, String studentNumber) {
			this(name, studentNumber, null);
		}
	}

	/** 현장(좌석) 참여인지 라이브 참여인지. 2차 명단의 추가/빠진 인원에만 붙인다. */
	public enum Attendance {
		SEAT,
		LIVE
	}

	public record NoticePayload(String title, String content) {
	}
}
