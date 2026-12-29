package com.example.rels.lecture.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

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
import com.example.rels.domain.lecture.service.LectureWebNotificationScheduler;
import com.example.rels.domain.lecture.service.LectureWebNotifications;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;

/** 웹 알림함 시간 알림: 디스코드와 따로, 봇 설정과 상관없이 돈다. */
@ExtendWith(MockitoExtension.class)
class LectureWebNotificationSchedulerTest {

	/** 정규 릴스: 목 16:20 승인 마감·1차 오픈, 금 16:20 1차 마감, 월 16:20~화 17:30 추가 모집, 화 19:30 강연 */
	private static final LocalDateTime APPROVAL = LocalDateTime.of(2026, 12, 3, 16, 20);
	private static final LocalDateTime ADDITIONAL_OPEN = APPROVAL.plusDays(4);
	private static final LocalDate LECTURE_DATE = LocalDate.of(2026, 12, 8);

	@Mock
	private LectureRepository lectureRepository;

	@Mock
	private LectureWebNotifications webNotifications;

	private final UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "3108", Role.USER, 1L);

	private LectureWebNotificationScheduler scheduler() {
		return new LectureWebNotificationScheduler(lectureRepository, webNotifications, "19:00");
	}

	private LectureEntity regularLecture() {
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "컴플렉스존", null, null, null, 20, 1L);
		lecture.applyWeeklyPlan(APPROVAL, APPROVAL, APPROVAL.plusDays(1), ADDITIONAL_OPEN, LECTURE_DATE.atTime(17, 30),
				LECTURE_DATE, LocalTime.of(19, 30), 110);
		return lecture;
	}

	private void given(LectureEntity... lectures) {
		when(lectureRepository.findAllByApprovalStatusAndStatusNot(ApprovalStatus.APPROVED, LectureStatus.CLOSE))
				.thenReturn(List.of(lectures));
	}

	@Test
	@DisplayName("개설이 확정되면 신청자에게 한 번만 알린다.")
	void notifiesConfirmedOnce() {
		LectureEntity lecture = regularLecture();
		LocalDateTime confirmedAt = APPROVAL.plusHours(2);
		lecture.markConfirmed(confirmedAt);
		given(lecture);

		LectureWebNotificationScheduler scheduler = scheduler();
		scheduler.notifyLectureEvents(confirmedAt.plusMinutes(1));
		scheduler.notifyLectureEvents(confirmedAt.plusMinutes(2));

		verify(webNotifications, times(1)).lectureConfirmed(lecture);
	}

	@Test
	@DisplayName("확정된 지 오래된 강연(처음 배포 등)은 알림을 만들지 않고 넘긴다.")
	void skipsOldConfirmation() {
		LectureEntity lecture = regularLecture();
		lecture.markConfirmed(APPROVAL.plusHours(2));
		given(lecture);

		scheduler().notifyLectureEvents(APPROVAL.plusDays(1));

		verify(webNotifications, never()).lectureConfirmed(any());
		assertNotNull(lecture.getWebConfirmedNotifiedAt());
	}

	@Test
	@DisplayName("추가 모집이 열리면 확정된 정규 릴스만 학생에게 알린다.")
	void notifiesAdditionalRecruitmentForConfirmedLecture() {
		LectureEntity confirmed = regularLecture();
		confirmed.markConfirmed(APPROVAL.plusHours(2));
		confirmed.markWebConfirmedNotified(APPROVAL.plusHours(2));
		LectureEntity unconfirmed = regularLecture();
		ReflectionTestUtils.setField(unconfirmed, "id", 2L);
		given(confirmed, unconfirmed);

		scheduler().notifyLectureEvents(ADDITIONAL_OPEN);

		verify(webNotifications).additionalRecruitmentOpened(confirmed);
		verify(webNotifications, never()).additionalRecruitmentOpened(unconfirmed);
	}

	@Test
	@DisplayName("강연 당일 19:00에 확정 강연의 신청자에게 안내하고, 그 전에는 보내지 않는다.")
	void notifiesReminderAtSeven() {
		LectureEntity lecture = regularLecture();
		lecture.markConfirmed(APPROVAL.plusHours(2));
		lecture.markWebConfirmedNotified(APPROVAL.plusHours(2));
		lecture.markWebAdditionalOpenNotified(ADDITIONAL_OPEN);
		given(lecture);

		LectureWebNotificationScheduler scheduler = scheduler();
		scheduler.notifyLectureEvents(LECTURE_DATE.atTime(18, 59));
		verify(webNotifications, never()).lectureReminder(any());

		scheduler.notifyLectureEvents(LECTURE_DATE.atTime(19, 0));
		verify(webNotifications).lectureReminder(lecture);
	}

	@Test
	@DisplayName("사설 강연은 시간 알림을 보내지 않는다.")
	void skipsPrivateLecture() {
		LectureEntity lecture = TestEntityFactory.createLecture("사설", "description", creator, "홈베이스",
				LECTURE_DATE, LocalTime.of(18, 0), APPROVAL, 20, 1L);
		lecture.markPrivate();
		lecture.markConfirmed(LECTURE_DATE.atTime(17, 0));
		given(lecture);

		scheduler().notifyLectureEvents(LECTURE_DATE.atTime(17, 1));

		verifyNoInteractions(webNotifications);
	}

	@Test
	@DisplayName("승인 마감 전 미처리 정규 릴스를 학생회에 다시 알린다.")
	void remindsPendingApprovals() {
		LectureEntity pending = regularLecture();
		ReflectionTestUtils.setField(pending, "approvalStatus", ApprovalStatus.PENDING);
		when(lectureRepository.findAllByApprovalStatusOrderByCreatedAtAsc(ApprovalStatus.PENDING)).thenReturn(List.of(pending));

		scheduler().remindPendingApprovals(APPROVAL.minusHours(3));

		verify(webNotifications).approvalReminder(List.of(pending));
	}
}
