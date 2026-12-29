package com.example.rels.domain.lecture.service;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureStatus;
import com.example.rels.domain.lecture.repository.LectureRepository;

/**
 * 시간이 지나야 생기는 웹 알림함 알림을 1분마다 확인해서 만든다. 디스코드 알림 스케줄러와 따로 동작한다(봇이 꺼져 있어도 돈다).
 * 알림마다 "보낸 시각"을 강연에 남겨 한 번만 보낸다.
 *
 * 예정 시각에서 10분 넘게 지난 알림은 만들지 않는다. 처음 배포했을 때나 서버가 멈췄다 켜졌을 때
 * 지난 일(이미 확정된 지 오래된 강연 등)의 알림이 한꺼번에 쌓이지 않게 하기 위해서다.
 * 사설 강연은 수락·거절 알림으로 충분해서 시간 알림을 보내지 않는다.
 */
@Component
public class LectureWebNotificationScheduler {

	private static final long LATE_LIMIT_MINUTES = 10;

	private final LectureRepository lectureRepository;
	private final LectureWebNotifications webNotifications;
	private final LocalTime reminderTime;

	public LectureWebNotificationScheduler(LectureRepository lectureRepository,
										   LectureWebNotifications webNotifications,
										   @Value("${rels.notification.reminder-time:19:00}") String reminderTime) {
		this.lectureRepository = lectureRepository;
		this.webNotifications = webNotifications;
		this.reminderTime = LocalTime.parse(reminderTime);
	}

	@Scheduled(fixedDelayString = "${rels.notification.sync-delay-ms:60000}")
	@Transactional
	public void notifyLectureEvents() {
		notifyLectureEvents(SchoolTime.now());
	}

	/** 기준 시각을 받아 처리한다. 테스트에서 시각을 고정하려고 분리했다. */
	@Transactional
	public void notifyLectureEvents(LocalDateTime now) {
		List<LectureEntity> lectures = lectureRepository.findAllByApprovalStatusAndStatusNot(ApprovalStatus.APPROVED, LectureStatus.CLOSE);
		for (LectureEntity lecture : lectures) {
			if (lecture.isPrivate()) {
				continue;
			}
			notifyConfirmed(lecture, now);
			notifyAdditionalRecruitmentOpened(lecture, now);
			notifyReminder(lecture, now);
		}
	}

	/** 개설이 확정되면 신청자에게 알린다. 확정된 지 오래됐거나 이미 시작한 강연이면 보내지 않고 넘긴다. */
	void notifyConfirmed(LectureEntity lecture, LocalDateTime now) {
		LocalDateTime confirmedAt = lecture.getConfirmedAt();
		if (lecture.getWebConfirmedNotifiedAt() != null || confirmedAt == null) {
			return;
		}
		if (!isLate(confirmedAt, now) && !hasStarted(lecture, now)) {
			webNotifications.lectureConfirmed(lecture);
		}
		lecture.markWebConfirmedNotified(now);
	}

	/** 정규 릴스: 추가 모집이 열리면(월 16:20) 학생에게 알린다. 개설 확정된 강연만 추가 모집을 연다. */
	void notifyAdditionalRecruitmentOpened(LectureEntity lecture, LocalDateTime now) {
		LocalDateTime openAt = lecture.getAdditionalOpenAt();
		if (!lecture.isRegular() || lecture.getWebAdditionalOpenNotifiedAt() != null || openAt == null || now.isBefore(openAt)) {
			return;
		}
		if (lecture.isConfirmed() && !isLate(openAt, now)) {
			webNotifications.additionalRecruitmentOpened(lecture);
		}
		lecture.markWebAdditionalOpenNotified(now);
	}

	/** 강연 당일 정해진 시각(기본 19:00)에 개설 확정 강연의 신청자에게 안내한다. 강연이 그보다 먼저 시작하면 보내지 않는다. */
	void notifyReminder(LectureEntity lecture, LocalDateTime now) {
		LocalDateTime start = lecture.getLectureStartDateTime();
		if (lecture.getWebReminderNotifiedAt() != null || start == null) {
			return;
		}
		LocalDateTime remindAt = lecture.getLectureDate().atTime(reminderTime);
		if (now.isBefore(remindAt)) {
			return;
		}
		if (lecture.isConfirmed() && now.isBefore(start) && !isLate(remindAt, now)) {
			webNotifications.lectureReminder(lecture);
		}
		lecture.markWebReminderNotified(now);
	}

	/**
	 * 정규 릴스 승인 마감(목 16:20) 전, 아직 승인·거절되지 않은 강연을 학생회에 다시 알린다.
	 * 기본은 목요일 12시부터 16시까지 매시 정각이다. 거절 사유가 있는 강연은 이미 처리한 것으로 보고 뺀다.
	 */
	@Scheduled(cron = "${rels.notification.approval-reminder-cron:0 0 12-16 * * THU}", zone = "Asia/Seoul")
	@Transactional
	public void remindPendingApprovals() {
		remindPendingApprovals(SchoolTime.now());
	}

	@Transactional
	public void remindPendingApprovals(LocalDateTime now) {
		List<LectureEntity> pending = lectureRepository.findAllByApprovalStatusOrderByCreatedAtAsc(ApprovalStatus.PENDING).stream()
				.filter(LectureEntity::isRegular)
				.filter(lecture -> lecture.getRejectionReason() == null)
				.filter(lecture -> lecture.getApprovalDeadline() != null && now.isBefore(lecture.getApprovalDeadline()))
				.toList();
		if (!pending.isEmpty()) {
			webNotifications.approvalReminder(pending);
		}
	}

	private boolean hasStarted(LectureEntity lecture, LocalDateTime now) {
		LocalDateTime start = lecture.getLectureStartDateTime();
		return start != null && !now.isBefore(start);
	}

	private boolean isLate(LocalDateTime dueAt, LocalDateTime now) {
		return now.isAfter(dueAt.plusMinutes(LATE_LIMIT_MINUTES));
	}
}
