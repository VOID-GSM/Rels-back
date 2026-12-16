package com.example.rels.lecture.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.Mockito.mock;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureStatus;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.lecture.service.LectureLifecycleHandler;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;

class LectureDurationTest {

    private final UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
    private final LectureLifecycleHandler lifecycleHandler = new LectureLifecycleHandler(mock(LectureEnrollmentRepository.class),
            mock(LectureLiveApplicationRepository.class));

    private LectureEntity lectureAt(LocalDate date, LocalTime time) {
        return TestEntityFactory.createLecture("title", "description", creator, "장소", date, time,
                date.atTime(time).minusDays(1), 30, 1L);
    }

    @Test
    @DisplayName("진행 시간이 비어 있으면 시작 후 60분에 끝나는 것으로 본다")
    void defaultDurationIsSixtyMinutes() {
        LectureEntity lecture = lectureAt(LocalDate.now().plusDays(3), LocalTime.of(19, 0));

        assertEquals(60, lecture.getDurationMinutes());
        assertEquals(lecture.getLectureStartDateTime().plusMinutes(60), lecture.getLectureEndDateTime());
    }

    @Test
    @DisplayName("진행 시간을 120분으로 정하면 시작 후 2시간에 끝난다")
    void twoHourLectureEndsAfterTwoHours() {
        LectureEntity lecture = lectureAt(LocalDate.now().plusDays(3), LocalTime.of(19, 0));
        lecture.updateDurationMinutes(120);

        assertEquals(LocalDate.now().plusDays(3).atTime(21, 0), lecture.getLectureEndDateTime());
    }

    @Test
    @DisplayName("강연 중에는 CLOSE가 아니고, 종료 시각이 지나면 CLOSE가 된다")
    void lectureClosesOnlyAfterEndTime() {
        LocalDate date = LocalDate.now().plusDays(3);
        LectureEntity lecture = lectureAt(date, LocalTime.of(19, 0));
        lecture.updateDurationMinutes(120);

        LectureStatus during = lifecycleHandler.resolveStatus(lecture, date.atTime(20, 30), 12);
        LectureStatus after = lifecycleHandler.resolveStatus(lecture, date.atTime(21, 1), 12);

        assertNotEquals(LectureStatus.CLOSE, during);
        assertEquals(LectureStatus.CLOSE, after);
    }
}
