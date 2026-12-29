package com.example.rels.domain.lecture.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureStatus;
import com.example.rels.domain.lecture.repository.LectureEnrollmentCountProjection;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationCountProjection;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.lecture.repository.LectureRepository;
import com.example.rels.global.discord.DiscordEventType;

@Component
public class LectureStatusScheduler {

	private final LectureRepository lectureRepository;
	private final LectureEnrollmentRepository lectureEnrollmentRepository;
	private final LectureLiveApplicationRepository liveApplicationRepository;
	private final LectureLifecycleHandler lifecycleHandler;
	private final LectureDiscordEvents discordEvents;
	private final LectureWebNotifications webNotifications;

	public LectureStatusScheduler(LectureRepository lectureRepository,
								  LectureEnrollmentRepository lectureEnrollmentRepository,
								  LectureLiveApplicationRepository liveApplicationRepository,
								  LectureLifecycleHandler lifecycleHandler,
								  LectureDiscordEvents discordEvents,
								  LectureWebNotifications webNotifications) {
		this.lectureRepository = lectureRepository;
		this.lectureEnrollmentRepository = lectureEnrollmentRepository;
		this.liveApplicationRepository = liveApplicationRepository;
		this.lifecycleHandler = lifecycleHandler;
		this.discordEvents = discordEvents;
		this.webNotifications = webNotifications;
	}

	@Scheduled(fixedDelayString = "${rels.lecture.lifecycle-sync-delay-ms:60000}")
	@Transactional
	public void syncLectureStatuses() {
		syncLectureStatuses(SchoolTime.now());
	}

	/** 기준 시각을 받아 처리한다. 테스트에서 시각을 고정하려고 분리했다. */
	@Transactional
	public void syncLectureStatuses(LocalDateTime now) {
		// CLOSE는 마지막 상태라 다시 볼 필요가 없다.
		List<LectureEntity> lectures = lectureRepository.findAllByStatusNot(LectureStatus.CLOSE);
		if (lectures.isEmpty()) return;

		List<Long> lectureIds = lectures.stream().map(LectureEntity::getId).toList();
		Map<Long, Long> enrolledCountByLectureId = getEnrolledCountByLectureId(lectureIds);
		Map<Long, Long> liveCountByLectureId = getLiveCountByLectureId(lectureIds);
		for (LectureEntity lecture : lectures) {
			expireIfApprovalDeadlinePassed(lecture, now);
			long enrolledCount = enrolledCountByLectureId.getOrDefault(lecture.getId(), 0L);
			long liveCount = liveCountByLectureId.getOrDefault(lecture.getId(), 0L);
			lifecycleHandler.refreshLectureLifecycle(lecture, now, enrolledCount, liveCount);
		}
	}

	/**
	 * 정규 릴스가 승인 마감(목 16:20)까지 승인되지 않았으면 그 주 개설을 끝내고(EXPIRED) 연사에게 알린다.
	 * 거절 사유가 남은 강연도 승인되지 않았으므로 같이 끝낸다. 알림은 커밋 뒤에 나간다.
	 */
	void expireIfApprovalDeadlinePassed(LectureEntity lecture, LocalDateTime now) {
		if (!lecture.isRegular() || lecture.getApprovalStatus() != ApprovalStatus.PENDING) {
			return;
		}
		LocalDateTime deadline = lecture.getApprovalDeadline();
		if (deadline != null && !now.isBefore(deadline)) {
			lecture.updateApprovalStatus(ApprovalStatus.EXPIRED, lecture.getRejectionReason());
			discordEvents.publish(DiscordEventType.LECTURE_NOT_OPENED, lecture);
			webNotifications.lectureNotOpened(lecture);
		}
	}

	private Map<Long, Long> getEnrolledCountByLectureId(List<Long> lectureIds) {
		return lectureEnrollmentRepository.countEnrollmentsByLectureIds(lectureIds).stream()
				.filter(projection -> projection.getStatus() == EnrollmentStatus.ENROLLED)
				.collect(Collectors.toMap(
						LectureEnrollmentCountProjection::getLectureId,
						LectureEnrollmentCountProjection::getEnrollmentCount));
	}

	private Map<Long, Long> getLiveCountByLectureId(List<Long> lectureIds) {
		return liveApplicationRepository.countByLectureIds(lectureIds).stream()
				.collect(Collectors.toMap(
						LectureLiveApplicationCountProjection::getLectureId,
						LectureLiveApplicationCountProjection::getLiveCount));
	}
}
