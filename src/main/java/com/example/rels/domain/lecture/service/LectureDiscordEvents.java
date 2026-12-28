package com.example.rels.domain.lecture.service;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.RosterEntry;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.global.discord.DiscordEvent;
import com.example.rels.global.discord.DiscordEvent.Attendance;
import com.example.rels.global.discord.DiscordEvent.LecturePayload;
import com.example.rels.global.discord.DiscordEvent.Person;
import com.example.rels.global.discord.DiscordEventType;

/**
 * 강연 엔티티로 디스코드 알림을 만들어 발행한다.
 * 연사 목록처럼 지연 로딩되는 값을 읽으므로 트랜잭션 안에서 불러야 한다.
 */
@Component
public class LectureDiscordEvents {

	private static final Comparator<Person> BY_STUDENT_NUMBER =
			Comparator.comparing(Person::studentNumber, Comparator.nullsLast(Comparator.naturalOrder()));

	private final LectureEnrollmentRepository lectureEnrollmentRepository;
	private final LectureLiveApplicationRepository liveApplicationRepository;
	private final ApplicationEventPublisher eventPublisher;

	public LectureDiscordEvents(LectureEnrollmentRepository lectureEnrollmentRepository,
								LectureLiveApplicationRepository liveApplicationRepository,
								ApplicationEventPublisher eventPublisher) {
		this.lectureEnrollmentRepository = lectureEnrollmentRepository;
		this.liveApplicationRepository = liveApplicationRepository;
		this.eventPublisher = eventPublisher;
	}

	public void publish(DiscordEventType type, LectureEntity lecture) {
		eventPublisher.publishEvent(DiscordEvent.ofLecture(type, toPayload(lecture)));
	}

	/** 현장(좌석 확정) 명단과 라이브 신청자 명단을 학번순으로 나눠 인원과 함께 보낸다. */
	public void publishWithRoster(DiscordEventType type, LectureEntity lecture) {
		List<RosterEntry> current = currentRoster(lecture);
		List<Person> roster = toPeople(current, Attendance.SEAT);
		List<Person> liveRoster = toPeople(current, Attendance.LIVE);
		eventPublisher.publishEvent(DiscordEvent.ofRoster(type, toPayload(lecture), roster, liveRoster,
				roster.size(), liveRoster.size(), null, null));
	}

	/** 1차 인원 공지 + 추가 모집 오픈. 공개 채널이라 이름 없이 인원만 보낸다. */
	public void publishAdditionalRecruitmentOpened(LectureEntity lecture) {
		List<RosterEntry> current = currentRoster(lecture);
		eventPublisher.publishEvent(DiscordEvent.ofRoster(DiscordEventType.ADDITIONAL_RECRUITMENT_OPENED, toPayload(lecture),
				null, null, count(current, Attendance.SEAT), count(current, Attendance.LIVE), null, null));
	}

	/**
	 * 추가 모집 마감 때 2차 명단을 보낸다. 1차 명단(lecture.firstRoster)과 비교해 추가·빠진 인원을 함께 담는다.
	 * 라이브로 신청했다가 좌석이 확정된 사람은 "빠짐(라이브)"과 "추가(현장)"로 각각 나온다.
	 * 1차 명단을 남기지 못한 강연(봇이 꺼져 있었던 경우 등)은 비교할 수 없어 추가·빠진 인원을 빼고 보낸다.
	 */
	public void publishSecondRoster(LectureEntity lecture) {
		List<RosterEntry> current = currentRoster(lecture);
		List<Person> roster = toPeople(current, Attendance.SEAT);
		List<Person> liveRoster = toPeople(current, Attendance.LIVE);
		List<Person> added = null;
		List<Person> removed = null;
		if (lecture.getRosterNotifiedAt() != null) {
			Set<RosterEntry> before = new LinkedHashSet<>(lecture.getFirstRoster());
			Set<RosterEntry> after = new LinkedHashSet<>(current);
			added = after.stream().filter(entry -> !before.contains(entry)).map(this::toPersonWithAttendance)
					.sorted(BY_STUDENT_NUMBER).toList();
			removed = before.stream().filter(entry -> !after.contains(entry)).map(this::toPersonWithAttendance)
					.sorted(BY_STUDENT_NUMBER).toList();
		}
		eventPublisher.publishEvent(DiscordEvent.ofRoster(DiscordEventType.ADDITIONAL_RECRUITMENT_CLOSED, toPayload(lecture),
				roster, liveRoster, roster.size(), liveRoster.size(), added, removed));
	}

	/** 승인 마감 전에 아직 처리되지 않은 강연들을 한 번에 알린다. */
	public void publishApprovalReminder(List<LectureEntity> lectures) {
		eventPublisher.publishEvent(DiscordEvent.ofLectures(DiscordEventType.APPROVAL_REMINDER,
				lectures.stream().map(this::toPayload).toList()));
	}

	/** 지금의 현장(좌석 확정)·라이브 신청 명단. 1차 명단을 남길 때도 쓴다. */
	public List<RosterEntry> currentRoster(LectureEntity lecture) {
		Stream<RosterEntry> seats = lectureEnrollmentRepository.findAllByLectureId(lecture.getId()).stream()
				.filter(enrollment -> enrollment.getStatus() == EnrollmentStatus.ENROLLED)
				.map(enrollment -> toEntry(enrollment.getUser(), Attendance.SEAT));
		Stream<RosterEntry> lives = liveApplicationRepository.findAllByLectureIdWithUser(lecture.getId()).stream()
				.map(application -> toEntry(application.getUser(), Attendance.LIVE));
		return Stream.concat(seats, lives).toList();
	}

	private RosterEntry toEntry(UserEntity user, Attendance attendance) {
		return new RosterEntry(user.getId(), user.getName(), user.getStudentNumber(), attendance.name());
	}

	private List<Person> toPeople(List<RosterEntry> entries, Attendance attendance) {
		return entries.stream()
				.filter(entry -> attendance.name().equals(entry.getAttendance()))
				.map(entry -> new Person(entry.getName(), entry.getStudentNumber()))
				.sorted(BY_STUDENT_NUMBER)
				.toList();
	}

	private long count(List<RosterEntry> entries, Attendance attendance) {
		return entries.stream().filter(entry -> attendance.name().equals(entry.getAttendance())).count();
	}

	private Person toPersonWithAttendance(RosterEntry entry) {
		return new Person(entry.getName(), entry.getStudentNumber(), Attendance.valueOf(entry.getAttendance()));
	}

	private LecturePayload toPayload(LectureEntity lecture) {
		Long creatorId = lecture.getCreator() == null ? null : lecture.getCreator().getId();
		List<Person> speakers = lecture.getSpeakers().stream()
				// 개설자를 맨 앞에, 나머지는 학번순
				.sorted(Comparator.comparing((UserEntity speaker) -> !speaker.getId().equals(creatorId))
						.thenComparing(UserEntity::getStudentNumber, Comparator.nullsLast(Comparator.naturalOrder())))
				.map(this::toPerson)
				.toList();

		return new LecturePayload(
				lecture.getId(),
				lecture.getTitle(),
				speakers,
				gradesToNotify(lecture),
				lecture.getLectureLocation(),
				lecture.getLectureDate(),
				lecture.getLectureTime(),
				lecture.getApplicationDeadline(),
				lecture.isLiveOnly()
		);
	}

	/**
	 * 디스코드에서 태그할 학년. 중점 학년이 있으면 그 학년만 태그한다.
	 * 없으면 학년별 정원 중 신청할 수 있는(정원 1명 이상) 학년만 태그하고, 학년별 정원도 없으면 빈 목록(봇이 전 학년 태그)이다.
	 */
	private List<Integer> gradesToNotify(LectureEntity lecture) {
		// 사설 강연은 개설자가 고른 중점 학년만 태그한다. 고르지 않았으면 빈 목록(봇이 태그 없이 올림)이다.
		if (!lecture.getTargetGrades().isEmpty() || lecture.isPrivate()) {
			return lecture.getTargetGrades();
		}
		return lecture.getCapacityByGrade().entrySet().stream()
				.filter(entry -> entry.getValue() != null && entry.getValue() > 0)
				.map(Map.Entry::getKey)
				.sorted()
				.toList();
	}

	private Person toPerson(UserEntity user) {
		return new Person(user.getName(), user.getStudentNumber());
	}
}
