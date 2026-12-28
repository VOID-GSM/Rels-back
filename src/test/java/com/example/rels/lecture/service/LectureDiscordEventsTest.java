package com.example.rels.lecture.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureLiveApplicationEntity;
import com.example.rels.domain.lecture.entity.RosterEntry;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.lecture.service.LectureDiscordEvents;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.global.discord.DiscordEvent;
import com.example.rels.global.discord.DiscordEvent.Attendance;
import com.example.rels.global.discord.DiscordEvent.Person;
import com.example.rels.global.discord.DiscordEventType;

@ExtendWith(MockitoExtension.class)
class LectureDiscordEventsTest {

    @Mock
    private LectureEnrollmentRepository lectureEnrollmentRepository;

    @Mock
    private LectureLiveApplicationRepository liveApplicationRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Test
    @DisplayName("연사는 개설자를 맨 앞에, 명단은 신청 확정자만 학번순으로 담는다")
    void buildsSpeakersAndRoster() {
        UserEntity creator = TestEntityFactory.createUser("c@test.com", "개설자", "3108", Role.USER, 1L);
        UserEntity coSpeaker = TestEntityFactory.createUser("s@test.com", "공동연사", "1101", Role.USER, 2L);
        UserEntity late = TestEntityFactory.createUser("a@test.com", "나중신청", "2103", Role.USER, 3L);
        UserEntity early = TestEntityFactory.createUser("b@test.com", "먼저신청", "1205", Role.USER, 4L);
        UserEntity waiting = TestEntityFactory.createUser("w@test.com", "대기자", "1102", Role.USER, 5L);

        LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "컴플렉스존",
                LocalDate.of(2026, 12, 8), LocalTime.of(19, 30), LocalDateTime.of(2026, 12, 4, 23, 55), 20, 10L);
        lecture.updateSpeakers(Set.of(coSpeaker));
        lecture.updateTargetGrades(Set.of(3, 2));

        when(lectureEnrollmentRepository.findAllByLectureId(10L)).thenReturn(List.of(
                TestEntityFactory.createEnrollment(lecture, late, EnrollmentStatus.ENROLLED, 1L),
                TestEntityFactory.createEnrollment(lecture, waiting, EnrollmentStatus.WAITING, 2L),
                TestEntityFactory.createEnrollment(lecture, early, EnrollmentStatus.ENROLLED, 3L)));

        new LectureDiscordEvents(lectureEnrollmentRepository, liveApplicationRepository, eventPublisher)
                .publishWithRoster(DiscordEventType.LECTURE_REMINDER, lecture);

        ArgumentCaptor<DiscordEvent> captor = ArgumentCaptor.forClass(DiscordEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        DiscordEvent event = captor.getValue();

        assertEquals(DiscordEventType.LECTURE_REMINDER, event.type());
        assertEquals(List.of("3108", "1101"),
                event.lecture().speakers().stream().map(Person::studentNumber).toList());
        assertEquals(List.of("1205", "2103"),
                event.roster().stream().map(Person::studentNumber).toList());
        assertEquals("컴플렉스존", event.lecture().location());
        assertEquals(List.of(2, 3), event.lecture().targetGrades());
    }

    @Test
    @DisplayName("중점 학년이 없으면 학년별 정원 중 신청할 수 있는 학년만 태그한다")
    void notifiesOnlyGradesWithCapacityWhenNoTargetGrades() {
        UserEntity creator = TestEntityFactory.createUser("c@test.com", "개설자", "3108", Role.USER, 1L);
        LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "컴플렉스존",
                LocalDate.of(2026, 12, 8), LocalTime.of(19, 30), LocalDateTime.of(2026, 12, 4, 23, 55), null, 10L);
        lecture.setCapacityByGrade(java.util.Map.of(1, 0, 2, 10, 3, 10));

        new LectureDiscordEvents(lectureEnrollmentRepository, liveApplicationRepository, eventPublisher)
                .publish(DiscordEventType.LECTURE_APPROVED, lecture);

        ArgumentCaptor<DiscordEvent> captor = ArgumentCaptor.forClass(DiscordEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertEquals(List.of(2, 3), captor.getValue().lecture().targetGrades());
    }

    @Test
    @DisplayName("명단은 현장(좌석 확정)과 라이브로 나눠 인원과 함께 보낸다")
    void splitsRosterIntoSeatAndLive() {
        UserEntity creator = TestEntityFactory.createUser("c@test.com", "개설자", "3108", Role.USER, 1L);
        UserEntity seat = TestEntityFactory.createUser("a@test.com", "현장", "2103", Role.USER, 3L);
        UserEntity live = TestEntityFactory.createUser("b@test.com", "라이브", "1205", Role.USER, 4L);
        LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "컴플렉스존",
                LocalDate.of(2026, 12, 8), LocalTime.of(19, 30), LocalDateTime.of(2026, 12, 4, 23, 55), 20, 10L);
        when(lectureEnrollmentRepository.findAllByLectureId(10L)).thenReturn(List.of(
                TestEntityFactory.createEnrollment(lecture, seat, EnrollmentStatus.ENROLLED, 1L)));
        when(liveApplicationRepository.findAllByLectureIdWithUser(10L)).thenReturn(List.of(
                new LectureLiveApplicationEntity(lecture, live)));

        new LectureDiscordEvents(lectureEnrollmentRepository, liveApplicationRepository, eventPublisher)
                .publishWithRoster(DiscordEventType.APPLICATION_CLOSED, lecture);

        ArgumentCaptor<DiscordEvent> captor = ArgumentCaptor.forClass(DiscordEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        DiscordEvent event = captor.getValue();
        assertEquals(List.of("2103"), event.roster().stream().map(Person::studentNumber).toList());
        assertEquals(List.of("1205"), event.liveRoster().stream().map(Person::studentNumber).toList());
        assertEquals(1L, event.enrolledCount());
        assertEquals(1L, event.liveCount());
    }

    @Test
    @DisplayName("2차 명단은 1차 명단과 비교해 추가·빠진 인원을 현장/라이브로 구분해 담는다")
    void secondRosterDiffsWithFirstRoster() {
        UserEntity creator = TestEntityFactory.createUser("c@test.com", "개설자", "3108", Role.USER, 1L);
        UserEntity stay = TestEntityFactory.createUser("a@test.com", "그대로", "1101", Role.USER, 3L);
        UserEntity moved = TestEntityFactory.createUser("b@test.com", "라이브에서현장", "1102", Role.USER, 4L);
        UserEntity canceled = TestEntityFactory.createUser("c2@test.com", "취소", "1103", Role.USER, 5L);
        UserEntity newcomer = TestEntityFactory.createUser("d@test.com", "추가모집", "1104", Role.USER, 6L);
        LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "컴플렉스존",
                LocalDate.of(2026, 12, 8), LocalTime.of(19, 30), LocalDateTime.of(2026, 12, 4, 23, 55), 20, 10L);
        lecture.saveFirstRoster(List.of(
                new RosterEntry(3L, "그대로", "1101", "SEAT"),
                new RosterEntry(4L, "라이브에서현장", "1102", "LIVE"),
                new RosterEntry(5L, "취소", "1103", "SEAT")));
        lecture.markRosterNotified(LocalDateTime.of(2026, 12, 4, 23, 56));
        when(lectureEnrollmentRepository.findAllByLectureId(10L)).thenReturn(List.of(
                TestEntityFactory.createEnrollment(lecture, stay, EnrollmentStatus.ENROLLED, 1L),
                TestEntityFactory.createEnrollment(lecture, moved, EnrollmentStatus.ENROLLED, 2L)));
        when(liveApplicationRepository.findAllByLectureIdWithUser(10L)).thenReturn(List.of(
                new LectureLiveApplicationEntity(lecture, newcomer)));

        new LectureDiscordEvents(lectureEnrollmentRepository, liveApplicationRepository, eventPublisher)
                .publishSecondRoster(lecture);

        ArgumentCaptor<DiscordEvent> captor = ArgumentCaptor.forClass(DiscordEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        DiscordEvent event = captor.getValue();
        assertEquals(DiscordEventType.ADDITIONAL_RECRUITMENT_CLOSED, event.type());
        assertEquals(List.of("1101", "1102"), event.roster().stream().map(Person::studentNumber).toList());
        assertEquals(List.of("1104"), event.liveRoster().stream().map(Person::studentNumber).toList());
        assertEquals(List.of(new Person("라이브에서현장", "1102", Attendance.SEAT), new Person("추가모집", "1104", Attendance.LIVE)),
                event.added());
        assertEquals(List.of(new Person("라이브에서현장", "1102", Attendance.LIVE), new Person("취소", "1103", Attendance.SEAT)),
                event.removed());
    }
}
