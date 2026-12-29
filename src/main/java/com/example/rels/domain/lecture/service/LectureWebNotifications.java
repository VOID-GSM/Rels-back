package com.example.rels.domain.lecture.service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.notification.entity.NotificationType;
import com.example.rels.domain.notification.service.NotificationService;
import com.example.rels.domain.user.entity.UserEntity;

/**
 * 강연 일로 생기는 웹 알림함 알림의 받는 사람과 문구를 정한다. 디스코드 알림과는 따로 동작한다.
 * 본인이 방금 한 행동(신청하자마자 확정 등)은 화면에서 바로 보이므로 알림을 만들지 않는다.
 * 연사 목록처럼 지연 로딩되는 값을 읽으므로 트랜잭션 안에서 불러야 한다.
 */
@Component
public class LectureWebNotifications {

	private final NotificationService notificationService;
	private final LectureAudience audience;

	public LectureWebNotifications(NotificationService notificationService, LectureAudience audience) {
		this.notificationService = notificationService;
		this.audience = audience;
	}

	/** 학생회 전원: 새 강연 접수 */
	public void lectureSubmitted(LectureEntity lecture) {
		notificationService.notifyAdmins(NotificationType.LECTURE_SUBMITTED, "새 강연이 접수됐어요",
				quote(lecture) + " 강연이 접수됐어요. 확인 후 승인해 주세요.", lecture.getId());
	}

	/** 학생회 전원: 승인 마감 전 미처리 강연. 제목은 3개까지 보여 주고 나머지는 개수로 적는다. */
	public void approvalReminder(List<LectureEntity> pending) {
		String titles = pending.stream().limit(3).map(this::quote).collect(Collectors.joining(", "));
		String more = pending.size() > 3 ? " 외 " + (pending.size() - 3) + "개" : "";
		notificationService.notifyAdmins(NotificationType.APPROVAL_REMINDER, "승인을 기다리는 강연이 " + pending.size() + "개 있어요",
				"목요일 16:20까지 처리해 주세요. " + titles + more, null);
	}

	/** 연사: 강연 승인 */
	public void lectureApproved(LectureEntity lecture) {
		notificationService.notify(speakerIds(lecture), NotificationType.LECTURE_APPROVED, "강연이 승인됐어요",
				quote(lecture) + " 강연이 승인됐어요.", lecture.getId());
	}

	/** 연사: 승인 마감까지 승인되지 않아 이번 주 미개설 */
	public void lectureNotOpened(LectureEntity lecture) {
		notificationService.notify(speakerIds(lecture), NotificationType.LECTURE_NOT_OPENED, "이번 주에 열리지 않았어요",
				quote(lecture) + " 강연이 승인 마감까지 처리되지 않아 이번 주에는 열리지 않아요. 다음 주 월~수에 다시 개설해 주세요.",
				lecture.getId());
	}

	/** 사설 강연 개설자: 신청이 들어옴. kind는 "좌석" 또는 "라이브"다. */
	public void privateRequestReceived(LectureEntity lecture, UserEntity applicant, String kind) {
		if (lecture.getCreator() == null) {
			return;
		}
		notificationService.notify(List.of(lecture.getCreator().getId()), NotificationType.PRIVATE_REQUEST_RECEIVED,
				"사설 강연에 신청이 들어왔어요",
				applicant.getName() + "님이 " + quote(lecture) + " 강연에 " + kind + " 신청했어요. 수락하거나 거절해 주세요.",
				lecture.getId());
	}

	/** 학생: 사설 강연 신청 수락. kind는 "좌석" 또는 "라이브"다. */
	public void privateRequestAccepted(LectureEntity lecture, Long userId, String kind) {
		notificationService.notify(List.of(userId), NotificationType.PRIVATE_REQUEST_ACCEPTED, "신청이 수락됐어요",
				quote(lecture) + " 강연 " + kind + " 신청이 수락됐어요.", lecture.getId());
	}

	/** 학생: 사설 강연 신청 거절 */
	public void privateRequestRejected(LectureEntity lecture, Long userId, String kind) {
		notificationService.notify(List.of(userId), NotificationType.PRIVATE_REQUEST_REJECTED, "신청이 거절됐어요",
				quote(lecture) + " 강연 " + kind + " 신청이 거절됐어요.", lecture.getId());
	}

	/** 학생: 좌석 대기에서 확정 */
	public void enrollmentPromoted(LectureEntity lecture, Long userId) {
		notificationService.notify(List.of(userId), NotificationType.ENROLLMENT_PROMOTED, "대기에서 확정됐어요",
				quote(lecture) + " 강연 좌석이 확정됐어요.", lecture.getId());
	}

	/** 신청자(좌석 확정 + 수락된 라이브): 강연 개설 확정 */
	public void lectureConfirmed(LectureEntity lecture) {
		notificationService.notify(audience.memberIds(lecture.getId()), NotificationType.LECTURE_CONFIRMED,
				"강연이 열려요", quote(lecture) + " 강연 개설이 확정됐어요.", lecture.getId());
	}

	/** 학생(중점 학년, 없으면 전 학년): 추가 모집 오픈 */
	public void additionalRecruitmentOpened(LectureEntity lecture) {
		notificationService.notifyStudents(lecture.getTargetGrades(), NotificationType.ADDITIONAL_RECRUITMENT_OPENED,
				"추가 모집이 열렸어요", quote(lecture) + " 강연 추가 모집이 열렸어요. 강연 2시간 전까지 신청할 수 있어요.",
				lecture.getId());
	}

	/** 신청자(좌석 확정 + 수락된 라이브): 강연 당일 안내 */
	public void lectureReminder(LectureEntity lecture) {
		String place = lecture.isLiveOnly() || lecture.getLectureLocation() == null
				? "라이브"
				: lecture.getLectureLocation();
		notificationService.notify(audience.memberIds(lecture.getId()), NotificationType.LECTURE_REMINDER,
				"오늘 강연이 있어요",
				quote(lecture) + " 강연이 오늘 " + lecture.getLectureTime() + "에 시작해요. 장소: " + place,
				lecture.getId());
	}

	private Set<Long> speakerIds(LectureEntity lecture) {
		return lecture.getSpeakers().stream().map(UserEntity::getId).collect(Collectors.toSet());
	}

	private String quote(LectureEntity lecture) {
		return "'" + lecture.getTitle() + "'";
	}
}
