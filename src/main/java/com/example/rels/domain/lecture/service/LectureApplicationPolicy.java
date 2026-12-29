package com.example.rels.domain.lecture.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.stream.Stream;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.entity.ApplicationPhase;
import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.user.repository.UserRepository;

/**
 * 신청 단계와 신청 가능 여부를 정한다. 좌석 신청과 라이브 신청이 같은 규칙을 쓴다.
 *
 * 정규 릴스: 목 16:20~금 16:20 1차, 금 16:20~월 16:20 잠금, 월 16:20~강연 2시간 전 추가 모집(확정된 강연만).
 * 신청·취소·대기 자동 승급은 1차와 추가 모집 기간에만 된다.
 * 특별 강연: 신청 시작~신청 마감이 1차이고, 그 밖의 규칙은 기존과 같다.
 */
@Component
public class LectureApplicationPolicy {

	private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("M월 d일(E) a h시 mm분", Locale.KOREAN);

	private final LectureTimeValidator timeValidator;
	private final LectureEnrollmentRepository lectureEnrollmentRepository;
	private final LectureLiveApplicationRepository liveApplicationRepository;
	private final UserRepository userRepository;

	public LectureApplicationPolicy(LectureTimeValidator timeValidator,
									LectureEnrollmentRepository lectureEnrollmentRepository,
									LectureLiveApplicationRepository liveApplicationRepository,
									UserRepository userRepository) {
		this.timeValidator = timeValidator;
		this.lectureEnrollmentRepository = lectureEnrollmentRepository;
		this.liveApplicationRepository = liveApplicationRepository;
		this.userRepository = userRepository;
	}

	public ApplicationPhase resolvePhase(LectureEntity lecture, LocalDateTime now) {
		// 승인 마감이 지나 개설되지 않은 강연은 끝났고, 아직 승인 전인 강연은 신청이 열리지 않았다.
		if (lecture.getApprovalStatus() == ApprovalStatus.EXPIRED) return ApplicationPhase.CLOSED;
		if (lecture.getApprovalStatus() != ApprovalStatus.APPROVED) return ApplicationPhase.BEFORE_OPEN;

		if (lecture.isRegular()) {
			if (now.isBefore(lecture.getApplicationOpenAt())) return ApplicationPhase.BEFORE_OPEN;
			if (now.isBefore(lecture.getApplicationDeadline())) return ApplicationPhase.FIRST;
			// 1차 마감까지 확정되지 않은 강연은 추가 모집 없이 끝난다.
			if (!lecture.isConfirmed()) return ApplicationPhase.CLOSED;
			if (now.isBefore(lecture.getAdditionalOpenAt())) return ApplicationPhase.LOCKED;
			if (now.isBefore(lecture.getAdditionalDeadline())) return ApplicationPhase.ADDITIONAL;
			return ApplicationPhase.CLOSED;
		}

		LocalDateTime start = lecture.getLectureStartDateTime();
		if (start != null && !now.isBefore(start)) return ApplicationPhase.CLOSED;
		if (now.isBefore(timeValidator.resolveApplicationOpenTime(lecture))) return ApplicationPhase.BEFORE_OPEN;
		LocalDateTime deadline = lecture.getApplicationDeadline();
		if (deadline != null && now.isAfter(deadline)) return ApplicationPhase.CLOSED;
		return ApplicationPhase.FIRST;
	}

	/** 정규 릴스에서 신청·취소·대기 승급이 되는 기간인지. */
	public boolean isRegularWindowOpen(LectureEntity lecture, LocalDateTime now) {
		ApplicationPhase phase = resolvePhase(lecture, now);
		return phase == ApplicationPhase.FIRST || phase == ApplicationPhase.ADDITIONAL;
	}

	/**
	 * 정규 릴스는 1차·추가 모집 기간에만 신청과 취소를 받는다. 특별 강연은 기존 규칙을 따르므로 보지 않는다.
	 * action은 오류 문구에 들어갈 동작 이름이다(예: "신청", "신청 취소").
	 */
	public void requireRegularWindowOpen(LectureEntity lecture, LocalDateTime now, String action) {
		if (!lecture.isRegular()) {
			return;
		}
		switch (resolvePhase(lecture, now)) {
			case FIRST, ADDITIONAL -> {
			}
			case BEFORE_OPEN -> throw new ResponseStatusException(HttpStatus.FORBIDDEN,
					"아직 신청 기간이 아닙니다. " + lecture.getApplicationOpenAt().format(TIME_FORMAT) + "부터 " + action + "할 수 있습니다.");
			case LOCKED -> throw new ResponseStatusException(HttpStatus.FORBIDDEN,
					"1차 신청이 마감됐습니다. 추가 모집이 열리는 " + lecture.getAdditionalOpenAt().format(TIME_FORMAT) + "부터 " + action + "할 수 있습니다.");
			case CLOSED -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "신청 기간이 끝나 " + action + "할 수 없습니다.");
		}
	}

	/**
	 * 사설 강연은 개설자가 정한 신청 마감이 지나면 좌석·라이브 신청을 받지 않는다(마감 뒤 대기 신청도 없다).
	 */
	public void requirePrivateBeforeDeadline(LectureEntity lecture, LocalDateTime now, String action) {
		if (!lecture.isPrivate()) {
			return;
		}
		LocalDateTime deadline = lecture.getApplicationDeadline();
		if (deadline != null && now.isAfter(deadline)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "신청 마감이 지나 " + action + "할 수 없습니다.");
		}
	}

	/**
	 * 같은 시간대 다른 강연에 좌석(확정·대기)이나 라이브를 이미 신청했으면 막는다.
	 * 같은 날 신청한 강연만 불러와 시작~종료 시각이 겹치는지 본다.
	 *
	 * 신청 트랜잭션은 그 강연 행만 잠그므로, 같은 학생이 겹치는 두 강연에 동시에 신청하면 둘 다 통과할 수 있다.
	 * 그래서 확인 전에 사용자 행을 잠가 한 학생의 신청을 차례로 처리한다. 잠금 순서는 항상 강연 → 사용자라 교착되지 않는다.
	 */
	public void validateNoTimeConflict(LectureEntity lecture, Long userId) {
		LocalDateTime start = lecture.getLectureStartDateTime();
		LocalDateTime end = lecture.getLectureEndDateTime();
		if (start == null) {
			return;
		}
		userRepository.findByIdForUpdate(userId);
		boolean overlaps = Stream.concat(
						lectureEnrollmentRepository.findOtherLecturesOnDate(userId, lecture.getId(), lecture.getLectureDate()).stream(),
						liveApplicationRepository.findOtherLecturesOnDate(userId, lecture.getId(), lecture.getLectureDate()).stream())
				.anyMatch(other -> other.getLectureStartDateTime() != null
						&& other.getLectureStartDateTime().isBefore(end)
						&& start.isBefore(other.getLectureEndDateTime()));
		if (overlaps) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "같은 시간에 신청한 다른 강연이 있습니다.");
		}
	}
}
