package com.example.rels.lecture.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.entity.ApplicationPhase;
import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureStatus;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.lecture.repository.LectureRepository;
import com.example.rels.domain.lecture.service.LectureAccessValidator;
import com.example.rels.domain.lecture.service.LectureApplicationPolicy;
import com.example.rels.domain.lecture.service.LectureDiscordEvents;
import com.example.rels.domain.lecture.service.LectureEnrollmentService;
import com.example.rels.domain.lecture.service.LectureLifecycleHandler;
import com.example.rels.domain.lecture.service.LectureStatusScheduler;
import com.example.rels.domain.lecture.service.LectureTimeValidator;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;
import com.example.rels.global.discord.DiscordEventType;

/** 정규 릴스 주간 일정의 신청 단계·신청 기간·시간 겹침·개설 확정 규칙. */
@ExtendWith(MockitoExtension.class)
class LectureApplicationPolicyTest {

	/** 승인 마감(=1차 오픈) 목 16:20, 1차 마감 금 16:20, 추가 모집 월 16:20 ~ 화 17:30, 강연 화 19:30. */
	private static final LocalDateTime APPROVAL = LocalDateTime.of(2030, 1, 3, 16, 20);
	private static final LocalDateTime FIRST_DEADLINE = APPROVAL.plusDays(1);
	private static final LocalDateTime ADDITIONAL_OPEN = APPROVAL.plusDays(4);
	private static final LocalDate LECTURE_DATE = APPROVAL.toLocalDate().plusDays(5);
	private static final LocalDateTime ADDITIONAL_DEADLINE = LECTURE_DATE.atTime(17, 30);

	@Mock
	private LectureEnrollmentRepository lectureEnrollmentRepository;

	@Mock
	private LectureLiveApplicationRepository liveApplicationRepository;

	@Mock
	private LectureRepository lectureRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private LectureDiscordEvents discordEvents;

	private LectureApplicationPolicy policy;
	private LectureLifecycleHandler lifecycleHandler;
	private UserEntity creator;

	@BeforeEach
	void setUp() {
		policy = new LectureApplicationPolicy(new LectureTimeValidator(), lectureEnrollmentRepository, liveApplicationRepository, userRepository);
		lifecycleHandler = new LectureLifecycleHandler(lectureEnrollmentRepository, liveApplicationRepository);
		creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
	}

	private LectureEntity regularLecture(boolean confirmed) {
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", null, null, null, 20, 1L);
		lecture.applyWeeklyPlan(APPROVAL, APPROVAL, FIRST_DEADLINE, ADDITIONAL_OPEN, ADDITIONAL_DEADLINE,
				LECTURE_DATE, LocalTime.of(19, 30), 110);
		if (confirmed) {
			lecture.markConfirmed(APPROVAL.plusHours(1));
		}
		return lecture;
	}

	@Test
	@DisplayName("정규 릴스 신청 단계는 1차 → 잠금 → 추가 모집 → 마감 순서로 바뀐다.")
	void resolvePhaseFollowsWeeklySchedule() {
		LectureEntity lecture = regularLecture(true);

		assertEquals(ApplicationPhase.BEFORE_OPEN, policy.resolvePhase(lecture, APPROVAL.minusMinutes(1)));
		assertEquals(ApplicationPhase.FIRST, policy.resolvePhase(lecture, APPROVAL));
		assertEquals(ApplicationPhase.LOCKED, policy.resolvePhase(lecture, FIRST_DEADLINE));
		assertEquals(ApplicationPhase.LOCKED, policy.resolvePhase(lecture, ADDITIONAL_OPEN.minusMinutes(1)));
		assertEquals(ApplicationPhase.ADDITIONAL, policy.resolvePhase(lecture, ADDITIONAL_OPEN));
		assertEquals(ApplicationPhase.CLOSED, policy.resolvePhase(lecture, ADDITIONAL_DEADLINE));
	}

	@Test
	@DisplayName("1차 마감까지 확정되지 않은 정규 릴스는 추가 모집 없이 마감된다.")
	void unconfirmedLectureClosesAfterFirstDeadline() {
		LectureEntity lecture = regularLecture(false);

		assertEquals(ApplicationPhase.CLOSED, policy.resolvePhase(lecture, FIRST_DEADLINE));
		assertEquals(ApplicationPhase.CLOSED, policy.resolvePhase(lecture, ADDITIONAL_OPEN));
	}

	@Test
	@DisplayName("승인 마감이 지나 개설되지 않은 강연은 마감, 승인 전 강연은 신청 전 단계다.")
	void resolvePhaseByApprovalStatus() {
		LectureEntity expired = regularLecture(false);
		expired.updateApprovalStatus(ApprovalStatus.EXPIRED, null);
		LectureEntity pending = regularLecture(false);
		pending.updateApprovalStatus(ApprovalStatus.PENDING, null);

		assertEquals(ApplicationPhase.CLOSED, policy.resolvePhase(expired, APPROVAL));
		assertEquals(ApplicationPhase.BEFORE_OPEN, policy.resolvePhase(pending, APPROVAL));
	}

	@Test
	@DisplayName("정규 릴스는 잠금 기간에 신청·취소를 막는다.")
	void requireRegularWindowOpenRejectsLockedPeriod() {
		LectureEntity lecture = regularLecture(true);

		var exception = assertThrows(ResponseStatusException.class,
				() -> policy.requireRegularWindowOpen(lecture, FIRST_DEADLINE.plusHours(1), "신청 취소"));

		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
		assertDoesNotThrow(() -> policy.requireRegularWindowOpen(lecture, ADDITIONAL_OPEN, "신청 취소"));
	}

	@Test
	@DisplayName("같은 날 시간이 겹치는 강연에 좌석이나 라이브를 신청했으면 막는다.")
	void validateNoTimeConflictRejectsOverlap() {
		LectureEntity lecture = regularLecture(true);
		LectureEntity overlapping = TestEntityFactory.createLecture("other", "description", creator, "장소",
				LECTURE_DATE, LocalTime.of(20, 0), null, 20, 2L);
		when(lectureEnrollmentRepository.findOtherLecturesOnDate(2L, 1L, LECTURE_DATE)).thenReturn(List.of());
		when(liveApplicationRepository.findOtherLecturesOnDate(2L, 1L, LECTURE_DATE)).thenReturn(List.of(overlapping));

		var exception = assertThrows(ResponseStatusException.class, () -> policy.validateNoTimeConflict(lecture, 2L));

		assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
	}

	@Test
	@DisplayName("같은 날이어도 시간이 겹치지 않으면 신청할 수 있다.")
	void validateNoTimeConflictAllowsSeparateTimes() {
		LectureEntity lecture = regularLecture(true);
		LectureEntity earlier = TestEntityFactory.createLecture("other", "description", creator, "장소",
				LECTURE_DATE, LocalTime.of(18, 0), null, 20, 2L);
		earlier.updateDurationMinutes(60);
		when(lectureEnrollmentRepository.findOtherLecturesOnDate(2L, 1L, LECTURE_DATE)).thenReturn(List.of(earlier));
		when(liveApplicationRepository.findOtherLecturesOnDate(2L, 1L, LECTURE_DATE)).thenReturn(List.of());

		assertDoesNotThrow(() -> policy.validateNoTimeConflict(lecture, 2L));
	}

	@Test
	@DisplayName("개설 인원은 현장(좌석 확정)만 세고, 한 번 확정되면 인원이 줄어도 확정을 유지한다.")
	void confirmationCountsOnlySeatsAndSticks() {
		LectureEntity lecture = regularLecture(false);
		LocalDateTime now = APPROVAL.plusHours(1);

		lifecycleHandler.refreshLectureLifecycle(lecture, now, 9, 30L);
		assertFalse(lecture.isConfirmed());
		assertEquals(LectureStatus.OPEN, lecture.getStatus());

		lifecycleHandler.refreshLectureLifecycle(lecture, now, 10);
		assertTrue(lecture.isConfirmed());
		assertEquals(LectureStatus.CONFIRMED, lecture.getStatus());

		lifecycleHandler.refreshLectureLifecycle(lecture, now.plusHours(1), 3);
		assertEquals(LectureStatus.CONFIRMED, lecture.getStatus());
		verify(liveApplicationRepository, never()).countApprovedByLectureId(any());
	}

	@Test
	@DisplayName("라이브 전용 강연은 라이브 신청 10명이면 개설 확정된다.")
	void liveOnlyLectureConfirmsByLiveApplicants() {
		LectureEntity lecture = regularLecture(false);
		lecture.updateLiveOnly(true);
		LocalDateTime now = APPROVAL.plusHours(1);
		when(liveApplicationRepository.countApprovedByLectureId(1L)).thenReturn(9L, 10L);

		lifecycleHandler.refreshLectureLifecycle(lecture, now, 0);
		assertFalse(lecture.isConfirmed());

		lifecycleHandler.refreshLectureLifecycle(lecture, now, 0);
		assertTrue(lecture.isConfirmed());
		assertEquals(LectureStatus.CONFIRMED, lecture.getStatus());
	}

	@Test
	@DisplayName("승인 마감이 지난 승인 대기 정규 릴스는 상태 동기화 때 EXPIRED가 되고 연사에게 미개설 알림을 보낸다. 마감 전이면 그대로다.")
	void statusSyncExpiresPendingRegularLectureAfterApprovalDeadline() {
		LectureEntity lecture = regularLecture(false);
		lecture.updateApprovalStatus(ApprovalStatus.PENDING, null);
		when(lectureRepository.findAllByStatusNot(LectureStatus.CLOSE)).thenReturn(List.of(lecture));
		LectureStatusScheduler scheduler = new LectureStatusScheduler(lectureRepository, lectureEnrollmentRepository,
				liveApplicationRepository, lifecycleHandler, discordEvents, mock(com.example.rels.domain.lecture.service.LectureWebNotifications.class));

		scheduler.syncLectureStatuses(APPROVAL.minusMinutes(1));
		assertEquals(ApprovalStatus.PENDING, lecture.getApprovalStatus());
		verify(discordEvents, never()).publish(any(), any());

		scheduler.syncLectureStatuses(APPROVAL);
		assertEquals(ApprovalStatus.EXPIRED, lecture.getApprovalStatus());
		verify(discordEvents).publish(DiscordEventType.LECTURE_NOT_OPENED, lecture);

		scheduler.syncLectureStatuses(APPROVAL.plusMinutes(1));
		verify(discordEvents, times(1)).publish(DiscordEventType.LECTURE_NOT_OPENED, lecture);
	}

	@Test
	@DisplayName("라이브 전용 강연은 좌석 신청을 받지 않는다.")
	void enrollRejectsLiveOnlyLecture() {
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, null,
				LocalDate.now().plusDays(2), LocalTime.NOON, LocalDateTime.now().plusDays(1), null, 1L);
		lecture.updateLiveOnly(true);
		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));
		LectureEnrollmentService service = new LectureEnrollmentService(lectureEnrollmentRepository, userRepository,
				new LectureTimeValidator(), lifecycleHandler, new LectureAccessValidator(lectureRepository),
				liveApplicationRepository, policy, mock(com.example.rels.domain.lecture.service.LectureWebNotifications.class));

		var exception = assertThrows(ResponseStatusException.class, () -> service.enroll(1L, 2L));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		verify(lectureEnrollmentRepository, never()).save(any());
	}

	@Test
	@DisplayName("정규 릴스는 신청 기간이 아니면 대기 중인 신청도 취소할 수 없다.")
	void cancelRejectsOutsideWindowForRegularLecture() {
		LectureEntity lecture = regularLecture(true);
		// 강연 일정이 미래(2030년)라 지금 시각은 항상 1차 오픈 전이다. 신청 기간이 아니면 취소가 막혀야 한다.
		UserEntity student = TestEntityFactory.createUser("student@test.com", "student", "1101", Role.USER, 2L);
		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 2L))
				.thenReturn(Optional.of(TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.WAITING, 5L)));
		LectureEnrollmentService service = new LectureEnrollmentService(lectureEnrollmentRepository, userRepository,
				new LectureTimeValidator(), lifecycleHandler, new LectureAccessValidator(lectureRepository),
				liveApplicationRepository, policy, mock(com.example.rels.domain.lecture.service.LectureWebNotifications.class));

		var exception = assertThrows(ResponseStatusException.class, () -> service.cancelEnrollment(1L, 2L));

		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
		verify(lectureEnrollmentRepository, never()).delete(any());
	}
}
