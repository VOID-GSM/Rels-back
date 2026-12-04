package com.example.rels.domain.lecture.service;

import java.util.Comparator;
import java.util.List;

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
				List.of(), // 중점 학년 기능이 생기면 채운다. 비어 있으면 봇이 전 학년을 태그한다.
				lecture.getLectureLocation(),
				lecture.getLectureDate(),
				lecture.getLectureTime(),
				lecture.getApplicationDeadline()
		);
	}

	private Person toPerson(UserEntity user) {
		return new Person(user.getName(), user.getStudentNumber());
	}
}
