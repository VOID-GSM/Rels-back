package com.example.rels.domain.lecture.service;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureStatus;
import com.example.rels.domain.lecture.repository.LectureRepository;
import com.example.rels.global.discord.DiscordBotClient;
import com.example.rels.global.discord.DiscordEventType;

/**
 * 시간이 지나야 생기는 디스코드 알림을 1분마다 확인해서 보낸다.
 * 알림마다 "보낸 시각"을 강연에 남겨 한 번만 보낸다. 명단을 뺀 나머지는 보내지 않고 넘긴 경우에도 남긴다.
 * 명단 시각은 실제로 보냈을 때만 남기므로, "명단을 보낸 강연 = 개설 확정돼 열린 강연"으로 쓴다.
 *
 * 예정 시각에서 10분 넘게 지난 알림은 보내지 않는다. 배포 직후나 서버가 멈췄다 켜졌을 때
 * 지난 알림이 한꺼번에 나가지 않게 하기 위해서다.
 */
@Component
public class LectureDiscordScheduler {

	private static final Logger log = LoggerFactory.getLogger(LectureDiscordScheduler.class);
	private static final long LATE_LIMIT_MINUTES = 10;

	private final LectureRepository lectureRepository;
	private final LectureTimeValidator timeValidator;
	private final LectureDiscordEvents discordEvents;
	private final DiscordBotClient botClient;
	private final LocalTime reminderTime;

	public LectureDiscordScheduler(LectureRepository lectureRepository,
								   LectureTimeValidator timeValidator,
								   LectureDiscordEvents discordEvents,
								   DiscordBotClient botClient,
								   @Value("${rels.discord.reminder-time:19:00}") String reminderTime) {
		this.lectureRepository = lectureRepository;
		this.timeValidator = timeValidator;
		this.discordEvents = discordEvents;
		this.botClient = botClient;
		this.reminderTime = LocalTime.parse(reminderTime);
	}

	@Scheduled(fixedDelayString = "${rels.discord.sync-delay-ms:60000}")
	@Transactional
	public void notifyLectureEvents() {
		notifyLectureEvents(SchoolTime.now());
	}

	/** 기준 시각을 받아 처리한다. 테스트에서 시각을 고정하려고 분리했다. */
	@Transactional
	public void notifyLectureEvents(LocalDateTime now) {
		if (!botClient.isEnabled()) {
			return;
		}
		List<LectureEntity> lectures = lectureRepository.findAllByApprovalStatusAndEndedNotifiedAtIsNull(ApprovalStatus.APPROVED);
		for (LectureEntity lecture : lectures) {
			if (lecture.isPrivate()) {
				// 사설 강연은 개설 공지만 하고 일정 알림·명단·소감 요청은 보내지 않는다. 다시 보지 않도록 끝난 것으로 남긴다.
				lecture.markEndedNotified(now);
				continue;
			}
			notifyApplicationOpened(lecture, now);
			notifyConfirmed(lecture, now);
			notifyRoster(lecture, now);
			notifyAdditionalRecruitmentOpened(lecture, now);
			notifySecondRoster(lecture, now);
			notifyReminder(lecture, now);
			notifyEnded(lecture, now);
		}
	}

	/**
	 * 신청 시작 시각이 되면 알린다.
	 * 신청 시작 시각이 지난 뒤에 승인됐으면 승인 알림이 신청 시작 알림을 대신하므로 보내지 않는다.
	 */
	void notifyApplicationOpened(LectureEntity lecture, LocalDateTime now) {
		if (lecture.getOpenNotifiedAt() != null) {
			return;
		}
		LocalDateTime openTime = timeValidator.resolveApplicationOpenTime(lecture);
		if (now.isBefore(openTime)) {
			return;
		}
		if (!isLate(openTime, now) && !isApprovedAfter(lecture, openTime)) {
			discordEvents.publish(DiscordEventType.APPLICATION_OPENED, lecture);
		}
		lecture.markOpenNotified(now);
	}

	/** 10명이 모여 CONFIRMED가 되면 알린다. 이미 시작한 강연이면 보내지 않는다. */
	void notifyConfirmed(LectureEntity lecture, LocalDateTime now) {
		if (lecture.getConfirmedNotifiedAt() != null || lecture.getStatus() != LectureStatus.CONFIRMED) {
			return;
		}
		if (!hasStarted(lecture, now)) {
			discordEvents.publish(DiscordEventType.LECTURE_CONFIRMED, lecture);
		}
		lecture.markConfirmedNotified(now);
	}

	/**
	 * 신청 마감이 지나 개설이 확정되면 담당 선생님께 명단을 보낸다.
	 * 마감 때 미달이었다가 학생회가 대기자를 받아 확정되면 그때 보낸다. 시작할 때까지 확정되지 않으면 보내지 않는다.
	 */
	void notifyRoster(LectureEntity lecture, LocalDateTime now) {
		LocalDateTime deadline = lecture.getApplicationDeadline();
		if (lecture.getRosterNotifiedAt() != null || deadline == null || now.isBefore(deadline)) {
			return;
		}
		if (lecture.getStatus() == LectureStatus.CONFIRMED && !hasStarted(lecture, now)) {
			discordEvents.publishWithRoster(DiscordEventType.APPLICATION_CLOSED, lecture);
			// 2차 명단에서 추가·빠진 인원을 계산하려고 보낸 명단을 남긴다.
			lecture.saveFirstRoster(discordEvents.currentRoster(lecture));
			lecture.markRosterNotified(now);
		}
	}

	/**
	 * 정규 릴스: 추가 모집이 열리면(월 16:20) 1차 인원과 추가 모집 오픈을 알린다. 개설 확정된 강연만 추가 모집을 연다.
	 */
	void notifyAdditionalRecruitmentOpened(LectureEntity lecture, LocalDateTime now) {
		LocalDateTime openAt = lecture.getAdditionalOpenAt();
		if (!lecture.isRegular() || lecture.getAdditionalOpenNotifiedAt() != null || openAt == null || now.isBefore(openAt)) {
			return;
		}
		if (lecture.isConfirmed() && !isLate(openAt, now)) {
			discordEvents.publishAdditionalRecruitmentOpened(lecture);
		}
		lecture.markAdditionalOpenNotified(now);
	}

	/**
	 * 정규 릴스: 추가 모집이 끝나면(강연 2시간 전) 담당 선생님께 2차 명단을 보낸다.
	 * 명단은 출결 처리에 필요해서 늦어도 강연 시작 전이면 보낸다.
	 */
	void notifySecondRoster(LectureEntity lecture, LocalDateTime now) {
		LocalDateTime deadline = lecture.getAdditionalDeadline();
		if (!lecture.isRegular() || lecture.getSecondRosterNotifiedAt() != null || deadline == null || now.isBefore(deadline)) {
			return;
		}
		if (lecture.isConfirmed() && !hasStarted(lecture, now)) {
			discordEvents.publishSecondRoster(lecture);
		}
		lecture.markSecondRosterNotified(now);
	}

	/**
	 * 정규 릴스 승인 마감(목 16:20) 전, 아직 승인·거절되지 않은 강연을 학생회 채널에 다시 알린다.
	 * 기본은 목요일 12시부터 16시까지 매시 정각이다. 거절 사유가 있는 강연은 이미 처리한 것으로 보고 뺀다.
	 */
	@Scheduled(cron = "${rels.discord.approval-reminder-cron:0 0 12-16 * * THU}", zone = "Asia/Seoul")
	@Transactional(readOnly = true)
	public void remindPendingApprovals() {
		remindPendingApprovals(SchoolTime.now());
	}

	@Transactional(readOnly = true)
	public void remindPendingApprovals(LocalDateTime now) {
		if (!botClient.isEnabled()) {
			return;
		}
		List<LectureEntity> pending = lectureRepository.findAllByApprovalStatusOrderByCreatedAtAsc(ApprovalStatus.PENDING).stream()
				.filter(LectureEntity::isRegular)
				.filter(lecture -> lecture.getRejectionReason() == null)
				.filter(lecture -> lecture.getApprovalDeadline() != null && now.isBefore(lecture.getApprovalDeadline()))
				.toList();
		if (!pending.isEmpty()) {
			discordEvents.publishApprovalReminder(pending);
		}
	}

	/**
	 * 강연 당일 정해진 시각(기본 19:00)에 참여 안내를 보낸다. 개설 확정된 강연만 보낸다.
	 * 릴스는 화요일 야자 시간(19:00 이후)에만 열리므로 강연 시작 전에 보내진다.
	 */
	void notifyReminder(LectureEntity lecture, LocalDateTime now) {
		LocalDateTime start = lecture.getLectureStartDateTime();
		if (lecture.getReminderNotifiedAt() != null || start == null) {
			return;
		}
		LocalDateTime remindAt = lecture.getLectureDate().atTime(reminderTime);
		if (now.isBefore(remindAt)) {
			return;
		}
		if (lecture.getStatus() == LectureStatus.CONFIRMED) {
			if (now.isBefore(start)) {
				discordEvents.publishWithRoster(DiscordEventType.LECTURE_REMINDER, lecture);
			} else if (!start.isAfter(remindAt)) {
				log.warn("참여 안내를 보내지 않음: 강연 시작({})이 안내 시각({})보다 이르거나 같음. lectureId={}",
						start, remindAt, lecture.getId());
			}
		}
		lecture.markReminderNotified(now);
	}

	/**
	 * 실제로 열린 강연(명단을 보낸 강연)이 끝나면 연사에게 소감 요청을 보낸다.
	 * 마감 전 잠깐 10명을 넘었다가 취소로 미달된 강연은 열리지 않았으므로 보내지 않는다.
	 */
	void notifyEnded(LectureEntity lecture, LocalDateTime now) {
		LocalDateTime end = lecture.getLectureEndDateTime();
		if (end == null || now.isBefore(end)) {
			return;
		}
		if (lecture.getRosterNotifiedAt() != null && !isLate(end, now)) {
			discordEvents.publish(DiscordEventType.LECTURE_ENDED, lecture);
		}
		lecture.markEndedNotified(now);
	}

	private boolean hasStarted(LectureEntity lecture, LocalDateTime now) {
		LocalDateTime start = lecture.getLectureStartDateTime();
		return start != null && !now.isBefore(start);
	}

	private boolean isApprovedAfter(LectureEntity lecture, LocalDateTime openTime) {
		LocalDateTime approvedAt = lecture.getApprovedAt();
		return approvedAt != null && !SchoolTime.fromServerTime(approvedAt).isBefore(openTime);
	}

	private boolean isLate(LocalDateTime dueAt, LocalDateTime now) {
		return now.isAfter(dueAt.plusMinutes(LATE_LIMIT_MINUTES));
	}
}
