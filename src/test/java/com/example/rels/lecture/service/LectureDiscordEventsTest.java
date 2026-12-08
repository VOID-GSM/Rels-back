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
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.service.LectureDiscordEvents;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.global.discord.DiscordEvent;
import com.example.rels.global.discord.DiscordEvent.Person;
import com.example.rels.global.discord.DiscordEventType;

@ExtendWith(MockitoExtension.class)
class LectureDiscordEventsTest {

    @Mock
    private LectureEnrollmentRepository lectureEnrollmentRepository;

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

        new LectureDiscordEvents(lectureEnrollmentRepository, eventPublisher)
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

        new LectureDiscordEvents(lectureEnrollmentRepository, eventPublisher)
                .publish(DiscordEventType.LECTURE_APPROVED, lecture);

        ArgumentCaptor<DiscordEvent> captor = ArgumentCaptor.forClass(DiscordEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertEquals(List.of(2, 3), captor.getValue().lecture().targetGrades());
    }
}
