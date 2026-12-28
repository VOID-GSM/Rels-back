package com.example.rels.lecture.service;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureStatus;
import com.example.rels.domain.lecture.repository.LectureRepository;
import com.example.rels.domain.lecture.service.LectureDiscordEvents;
import com.example.rels.domain.lecture.service.LectureDiscordScheduler;
import com.example.rels.domain.lecture.service.LectureTimeValidator;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.global.discord.DiscordBotClient;
import com.example.rels.global.discord.DiscordEventType;

@ExtendWith(MockitoExtension.class)
class LectureDiscordSchedulerTest {

    /** 화요일 19:30 강연, 마감은 금요일 23:55 */
    private static final LocalDateTime LECTURE_START = LocalDateTime.of(2026, 12, 8, 19, 30);
    private static final LocalDateTime DEADLINE = LocalDateTime.of(2026, 12, 4, 23, 55);

    @Mock
    private LectureRepository lectureRepository;

    @Mock
    private LectureDiscordEvents discordEvents;

    @Mock
    private DiscordBotClient botClient;

    private final UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "3108", Role.USER, 1L);

    private LectureDiscordScheduler scheduler() {
        return new LectureDiscordScheduler(lectureRepository, new LectureTimeValidator(), discordEvents, botClient, "19:00");
    }

    private LectureEntity lecture(LectureStatus status) {
        LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "컴플렉스존",
                LECTURE_START.toLocalDate(), LECTURE_START.toLocalTime(), DEADLINE, 20, 1L);
        lecture.updateApplicationOpenAt(LocalDateTime.of(2026, 12, 2, 16, 20));
        lecture.setStatus(status);
        return lecture;
    }

    private void given(LectureEntity... lectures) {
        when(botClient.isEnabled()).thenReturn(true);
        when(lectureRepository.findAllByApprovalStatusAndEndedNotifiedAtIsNull(ApprovalStatus.APPROVED))
                .thenReturn(List.of(lectures));
    }

    @Test
    @DisplayName("봇 주소가 설정되지 않으면 아무것도 조회하지 않는다")
    void doesNothingWhenBotIsDisabled() {
        when(botClient.isEnabled()).thenReturn(false);

        scheduler().notifyLectureEvents(LocalDateTime.of(2026, 12, 3, 12, 0));

        verifyNoInteractions(lectureRepository, discordEvents);
    }

    @Test
    @DisplayName("신청 시작 시각이 되면 한 번 알린다")
    void sendsApplicationOpenedOnce() {
        LectureEntity lecture = lecture(LectureStatus.OPEN);
        given(lecture);

        LectureDiscordScheduler scheduler = scheduler();
        scheduler.notifyLectureEvents(LocalDateTime.of(2026, 12, 2, 16, 20));
        scheduler.notifyLectureEvents(LocalDateTime.of(2026, 12, 2, 16, 21));

        verify(discordEvents, times(1)).publish(eq(DiscordEventType.APPLICATION_OPENED), same(lecture));
    }

    @Test
    @DisplayName("10분 넘게 지난 신청 시작 알림은 보내지 않고 처리만 한다")
    void skipsLateApplicationOpened() {
        LectureEntity lecture = lecture(LectureStatus.OPEN);
        given(lecture);

        scheduler().notifyLectureEvents(LocalDateTime.of(2026, 12, 2, 16, 31));

        verify(discordEvents, never()).publish(eq(DiscordEventType.APPLICATION_OPENED), any());
        assertNotNull(lecture.getOpenNotifiedAt());
    }

    @Test
    @DisplayName("신청 시작 시각이 지난 뒤 승인됐으면 승인 알림이 대신하므로 신청 시작 알림을 보내지 않는다")
    void skipsApplicationOpenedWhenApprovedAfterOpenTime() {
        LectureEntity lecture = lecture(LectureStatus.OPEN);
        // 서버 시각(UTC) 07:25 = 학교 시각 16:25, 신청 시작(16:20) 이후 승인
        ReflectionTestUtils.setField(lecture, "approvedAt", LocalDateTime.of(2026, 12, 2, 7, 25));
        given(lecture);

        scheduler().notifyLectureEvents(LocalDateTime.of(2026, 12, 2, 16, 26));

        verify(discordEvents, never()).publish(eq(DiscordEventType.APPLICATION_OPENED), any());
        assertNotNull(lecture.getOpenNotifiedAt());
    }

    @Test
    @DisplayName("10명이 모여 개설 확정되면 한 번만 알린다")
    void sendsConfirmedOnlyOnce() {
        LectureEntity lecture = lecture(LectureStatus.CONFIRMED);
        given(lecture);

        LectureDiscordScheduler scheduler = scheduler();
        scheduler.notifyLectureEvents(LocalDateTime.of(2026, 12, 3, 12, 0));
        scheduler.notifyLectureEvents(LocalDateTime.of(2026, 12, 3, 12, 1));

        verify(discordEvents, times(1)).publish(eq(DiscordEventType.LECTURE_CONFIRMED), same(lecture));
    }

    @Test
    @DisplayName("신청 마감이 지나고 개설 확정이면 담당 선생님께 명단을 보낸다")
    void sendsRosterAfterDeadlineWhenConfirmed() {
        LectureEntity lecture = lecture(LectureStatus.CONFIRMED);
        given(lecture);

        scheduler().notifyLectureEvents(DEADLINE.plusMinutes(1));

        verify(discordEvents).publishWithRoster(eq(DiscordEventType.APPLICATION_CLOSED), same(lecture));
        assertNotNull(lecture.getRosterNotifiedAt());
    }

    @Test
    @DisplayName("신청 마감이 지났어도 미달이면 명단을 보내지 않고 확정될 때까지 기다린다")
    void waitsForConfirmationBeforeSendingRoster() {
        LectureEntity lecture = lecture(LectureStatus.UNCONFIRMED);
        given(lecture);

        scheduler().notifyLectureEvents(DEADLINE.plusMinutes(1));

        verify(discordEvents, never()).publishWithRoster(eq(DiscordEventType.APPLICATION_CLOSED), any());
        assertNull(lecture.getRosterNotifiedAt());
    }

    @Test
    @DisplayName("강연 당일 19:00에 개설 확정 강연의 참여 안내를 보내고, 그 전에는 보내지 않는다")
    void sendsReminderAtSevenOnLectureDay() {
        LectureEntity lecture = lecture(LectureStatus.CONFIRMED);
        given(lecture);

        LectureDiscordScheduler scheduler = scheduler();
        scheduler.notifyLectureEvents(LocalDateTime.of(2026, 12, 8, 18, 59));
        verify(discordEvents, never()).publishWithRoster(eq(DiscordEventType.LECTURE_REMINDER), any());

        scheduler.notifyLectureEvents(LocalDateTime.of(2026, 12, 8, 19, 0));
        verify(discordEvents).publishWithRoster(eq(DiscordEventType.LECTURE_REMINDER), same(lecture));
    }

    @Test
    @DisplayName("개설 확정되지 않은 강연은 참여 안내를 보내지 않는다")
    void skipsReminderForUnconfirmedLecture() {
        LectureEntity lecture = lecture(LectureStatus.UNCONFIRMED);
        given(lecture);

        scheduler().notifyLectureEvents(LocalDateTime.of(2026, 12, 8, 19, 0));

        verify(discordEvents, never()).publishWithRoster(eq(DiscordEventType.LECTURE_REMINDER), any());
        assertNotNull(lecture.getReminderNotifiedAt());
    }

    @Test
    @DisplayName("명단을 보낸(실제로 열린) 강연이 끝나면 소감 요청을 보낸다")
    void sendsEndedForHeldLecture() {
        LectureEntity lecture = lecture(LectureStatus.CLOSE);
        lecture.markRosterNotified(DEADLINE.plusMinutes(1));
        given(lecture);

        scheduler().notifyLectureEvents(LECTURE_START.plusMinutes(61));

        verify(discordEvents).publish(eq(DiscordEventType.LECTURE_ENDED), same(lecture));
        assertNotNull(lecture.getEndedNotifiedAt());
    }

    @Test
    @DisplayName("열리지 않은 강연은 끝나도 소감 요청을 보내지 않는다")
    void skipsEndedForLectureNotHeld() {
        LectureEntity lecture = lecture(LectureStatus.CLOSE);
        lecture.markConfirmedNotified(LocalDateTime.of(2026, 12, 3, 12, 0)); // 잠깐 확정됐다가 미달된 경우
        given(lecture);

        scheduler().notifyLectureEvents(LECTURE_START.plusMinutes(61));

        verify(discordEvents, never()).publish(eq(DiscordEventType.LECTURE_ENDED), any());
        assertNotNull(lecture.getEndedNotifiedAt());
    }

    /** 정규 릴스: 목 16:20 승인 마감·1차 오픈, 금 16:20 1차 마감, 월 16:20~화 17:30 추가 모집, 화 19:30 강연 */
    private static final LocalDateTime APPROVAL = LocalDateTime.of(2026, 12, 3, 16, 20);
    private static final LocalDateTime ADDITIONAL_OPEN = APPROVAL.plusDays(4);
    private static final LocalDateTime ADDITIONAL_DEADLINE = LocalDateTime.of(2026, 12, 8, 17, 30);

    private LectureEntity regularLecture(boolean confirmed) {
        LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "컴플렉스존",
                null, null, null, 20, 1L);
        lecture.applyWeeklyPlan(APPROVAL, APPROVAL, APPROVAL.plusDays(1), ADDITIONAL_OPEN, ADDITIONAL_DEADLINE,
                LocalDate.of(2026, 12, 8), LocalTime.of(19, 30), 110);
        if (confirmed) {
            lecture.markConfirmed(APPROVAL.plusHours(1));
        }
        lecture.setStatus(confirmed ? LectureStatus.CONFIRMED : LectureStatus.UNCONFIRMED);
        return lecture;
    }

    @Test
    @DisplayName("정규 릴스는 추가 모집이 열리면 한 번만 추가 모집 오픈을 알린다")
    void notifiesAdditionalRecruitmentOpenedOnce() {
        LectureEntity lecture = regularLecture(true);
        given(lecture);

        LectureDiscordScheduler scheduler = scheduler();
        scheduler.notifyLectureEvents(ADDITIONAL_OPEN.minusMinutes(1));
        verify(discordEvents, never()).publishAdditionalRecruitmentOpened(any());

        scheduler.notifyLectureEvents(ADDITIONAL_OPEN);
        scheduler.notifyLectureEvents(ADDITIONAL_OPEN.plusMinutes(1));
        verify(discordEvents, times(1)).publishAdditionalRecruitmentOpened(same(lecture));
    }

    @Test
    @DisplayName("1차에서 확정되지 않은 정규 릴스는 추가 모집 알림과 2차 명단을 보내지 않는다")
    void skipsAdditionalNotificationsForUnconfirmedRegularLecture() {
        LectureEntity lecture = regularLecture(false);
        given(lecture);

        scheduler().notifyLectureEvents(ADDITIONAL_DEADLINE);

        verify(discordEvents, never()).publishAdditionalRecruitmentOpened(any());
        verify(discordEvents, never()).publishSecondRoster(any());
        assertNotNull(lecture.getSecondRosterNotifiedAt());
    }

    @Test
    @DisplayName("정규 릴스는 추가 모집 마감 때 2차 명단을 보내고, 1차 명단을 보낼 때 그 명단을 남긴다")
    void sendsSecondRosterAtAdditionalDeadline() {
        LectureEntity lecture = regularLecture(true);
        given(lecture);

        LectureDiscordScheduler scheduler = scheduler();
        scheduler.notifyLectureEvents(APPROVAL.plusDays(1));
        verify(discordEvents).currentRoster(same(lecture));
        verify(discordEvents, never()).publishSecondRoster(any());

        scheduler.notifyLectureEvents(ADDITIONAL_DEADLINE);
        verify(discordEvents).publishSecondRoster(same(lecture));
    }

    @Test
    @DisplayName("승인 마감 전 미처리 정규 릴스만 모아 재알림하고, 거절했거나 마감이 지난 강연은 뺀다")
    void remindsOnlyUnhandledRegularLecturesBeforeDeadline() {
        LectureEntity pending = regularLecture(false);
        ReflectionTestUtils.setField(pending, "approvalStatus", ApprovalStatus.PENDING);
        LectureEntity rejected = regularLecture(false);
        ReflectionTestUtils.setField(rejected, "approvalStatus", ApprovalStatus.PENDING);
        ReflectionTestUtils.setField(rejected, "rejectionReason", "장소 확인 필요");
        LectureEntity special = TestEntityFactory.createLecture("special", "description", creator, "컴플렉스존",
                LECTURE_START.toLocalDate(), LECTURE_START.toLocalTime(), DEADLINE, 20, 2L);
        ReflectionTestUtils.setField(special, "approvalStatus", ApprovalStatus.PENDING);
        when(botClient.isEnabled()).thenReturn(true);
        when(lectureRepository.findAllByApprovalStatusOrderByCreatedAtAsc(ApprovalStatus.PENDING))
                .thenReturn(List.of(pending, rejected, special));

        LectureDiscordScheduler scheduler = scheduler();
        scheduler.remindPendingApprovals(APPROVAL.minusHours(4));
        verify(discordEvents).publishApprovalReminder(List.of(pending));

        scheduler.remindPendingApprovals(APPROVAL);
        verify(discordEvents, times(1)).publishApprovalReminder(any());
    }
}
