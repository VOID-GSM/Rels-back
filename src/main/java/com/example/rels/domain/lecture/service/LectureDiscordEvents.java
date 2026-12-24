package com.example.rels.domain.lecture.service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.global.discord.DiscordEvent;
import com.example.rels.global.discord.DiscordEvent.LecturePayload;
import com.example.rels.global.discord.DiscordEvent.Person;
import com.example.rels.global.discord.DiscordEventType;

/**
 * 강연 엔티티로 디스코드 알림을 만들어 발행한다.
 * 연사 목록처럼 지연 로딩되는 값을 읽으므로 트랜잭션 안에서 불러야 한다.
 */
@Component
public class LectureDiscordEvents {

	private final LectureEnrollmentRepository lectureEnrollmentRepository;
	private final ApplicationEventPublisher eventPublisher;

	public LectureDiscordEvents(LectureEnrollmentRepository lectureEnrollmentRepository,
								ApplicationEventPublisher eventPublisher) {
		this.lectureEnrollmentRepository = lectureEnrollmentRepository;
		this.eventPublisher = eventPublisher;
	}

	public void publish(DiscordEventType type, LectureEntity lecture) {
		eventPublisher.publishEvent(DiscordEvent.ofLecture(type, toPayload(lecture)));
	}

	/** 신청 확정(ENROLLED)된 학생 명단을 학번순으로 함께 보낸다. */
	public void publishWithRoster(DiscordEventType type, LectureEntity lecture) {
		List<Person> roster = lectureEnrollmentRepository.findAllByLectureId(lecture.getId()).stream()
				.filter(enrollment -> enrollment.getStatus() == EnrollmentStatus.ENROLLED)
				.map(enrollment -> toPerson(enrollment.getUser()))
				.sorted(Comparator.comparing(Person::studentNumber, Comparator.nullsLast(Comparator.naturalOrder())))
				.toList();
		eventPublisher.publishEvent(DiscordEvent.ofLecture(type, toPayload(lecture), roster));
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
		if (!lecture.getTargetGrades().isEmpty()) {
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
