package com.example.rels.domain.lecture.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.response.LiveApplicantResponse;
import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEnrollmentEntity;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureLiveApplicationEntity;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;

/**
 * 라이브 시청 신청. 좌석과 별개로 인원 제한 없이 받는다.
 * 좌석이 확정된 학생, 연사, 학생회는 신청 없이 볼 수 있어서 신청하지 않고, 좌석 대기 중인 학생은 새로 신청할 수 없다.
 * 라이브 신청자가 좌석 신청을 해서 확정되면 라이브 신청은 지워지고, 대기가 되면 남아 있다가 확정될 때 지워진다.
 */
@Service
public class LectureLiveApplicationService {

	private final LectureAccessValidator accessValidator;
	private final LectureLiveApplicationRepository liveApplicationRepository;
	private final LectureEnrollmentRepository lectureEnrollmentRepository;
	private final UserRepository userRepository;
	private final LectureApplicationPolicy applicationPolicy;
	private final LectureLifecycleHandler lifecycleHandler;
	private final LectureWebNotifications webNotifications;

	public LectureLiveApplicationService(LectureAccessValidator accessValidator,
										 LectureLiveApplicationRepository liveApplicationRepository,
										 LectureEnrollmentRepository lectureEnrollmentRepository,
										 UserRepository userRepository,
										 LectureApplicationPolicy applicationPolicy,
										 LectureLifecycleHandler lifecycleHandler,
										 LectureWebNotifications webNotifications) {
		this.accessValidator = accessValidator;
		this.liveApplicationRepository = liveApplicationRepository;
		this.lectureEnrollmentRepository = lectureEnrollmentRepository;
		this.userRepository = userRepository;
		this.applicationPolicy = applicationPolicy;
		this.lifecycleHandler = lifecycleHandler;
		this.webNotifications = webNotifications;
	}

	/** 강연에 락을 걸어 좌석 신청과 동시에 들어와도 한쪽으로만 처리되게 한다. */
	@Transactional
	public void apply(Long lectureId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);
		validateOpen(lecture);
		LocalDateTime now = SchoolTime.now();
		// 정규 릴스는 라이브 신청도 좌석과 같은 기간(1차·추가 모집)에만 받는다.
		applicationPolicy.requireRegularWindowOpen(lecture, now, "라이브 신청");
		applicationPolicy.requirePrivateBeforeDeadline(lecture, now, "라이브 신청");
		if (lecture.isSpeaker(userId) || role == Role.ADMIN) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "연사와 학생회는 라이브 신청 없이 볼 수 있습니다.");
		}
		EnrollmentStatus seatStatus = lectureEnrollmentRepository.findByLectureIdAndUserId(lectureId, userId)
				.map(LectureEnrollmentEntity::getStatus)
				.orElse(null);
		if (seatStatus == EnrollmentStatus.ENROLLED) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "좌석이 확정돼 라이브 신청 없이도 라이브를 볼 수 있습니다.");
		}
		if (seatStatus == EnrollmentStatus.WAITING) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "좌석 대기 중에는 라이브 신청을 할 수 없습니다. 대기를 취소한 뒤 신청해 주세요.");
		}
		if (seatStatus == EnrollmentStatus.REQUESTED) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "좌석 신청이 수락 대기 중이라 라이브 신청을 할 수 없습니다. 좌석 신청을 취소한 뒤 신청해 주세요.");
		}
		if (liveApplicationRepository.existsByLectureIdAndUserId(lectureId, userId)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 라이브 신청을 했습니다.");
		}
		applicationPolicy.validateNoTimeConflict(lecture, userId);
		UserEntity user = userRepository.findById(userId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));
		LectureLiveApplicationEntity application = new LectureLiveApplicationEntity(lecture, user);
		if (lecture.isPrivate()) {
			// 사설 강연은 라이브 신청도 개설자가 수락해야 볼 수 있다.
			application.markAwaitingApproval();
		}
		liveApplicationRepository.save(application);
		if (!application.isApproved()) {
			webNotifications.privateRequestReceived(lecture, user, "라이브");
		}
		// 라이브 전용 강연은 라이브 신청 10명이 개설 기준이라 확정 여부를 다시 본다.
		lifecycleHandler.refreshLectureLifecycle(lecture, now);
	}

	@Transactional
	public void cancel(Long lectureId, Long userId) {
		LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);
		LocalDateTime now = SchoolTime.now();
		if (!now.isBefore(lecture.getLectureEndDateTime())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "강연이 끝나 라이브 신청을 취소할 수 없습니다.");
		}
		applicationPolicy.requireRegularWindowOpen(lecture, now, "라이브 신청 취소");
		LectureLiveApplicationEntity application = liveApplicationRepository.findByLectureIdAndUserId(lectureId, userId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
						"라이브 신청 내역이 없습니다. 좌석이 확정된 경우는 좌석 신청을 취소해 주세요."));
		liveApplicationRepository.delete(application);
		if (lecture.isPrivate()) {
			// 사설 강연은 수락된 사람이 0명이 되면 다시 미확정이라 확정 여부를 다시 본다.
			lifecycleHandler.refreshLectureLifecycle(lecture, now);
		}
	}

	/** 연사와 학생회만 본다. 좌석 확정자를 먼저, 그다음 라이브 신청자를 신청 순으로 보여 준다. */
	@Transactional(readOnly = true)
	public List<LiveApplicantResponse> getApplicants(Long lectureId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		if (role != Role.ADMIN && !lecture.isSpeaker(userId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "연사 또는 학생회만 라이브 신청자를 볼 수 있습니다.");
		}
		List<LiveApplicantResponse> applicants = new ArrayList<>();
		lectureEnrollmentRepository.findAllByLectureId(lectureId).stream()
				.filter(enrollment -> enrollment.getStatus() == EnrollmentStatus.ENROLLED)
				.map(LectureEnrollmentEntity::getUser)
				.sorted(Comparator.comparing(UserEntity::getStudentNumber, Comparator.nullsLast(Comparator.naturalOrder())))
				.forEach(user -> applicants.add(
						new LiveApplicantResponse(user.getId(), user.getName(), user.getStudentNumber(), true, null)));
		liveApplicationRepository.findAllByLectureIdWithUser(lectureId)
				.forEach(application -> applicants.add(new LiveApplicantResponse(
						application.getUser().getId(),
						application.getUser().getName(),
						application.getUser().getStudentNumber(),
						false,
						application.getAppliedAt())));
		return applicants;
	}

	private void validateOpen(LectureEntity lecture) {
		if (lecture.getApprovalStatus() != ApprovalStatus.APPROVED) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "승인된 강연만 라이브 신청을 받습니다.");
		}
		LocalDateTime end = lecture.getLectureEndDateTime();
		if (end == null || !SchoolTime.now().isBefore(end)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "강연이 끝나 라이브 신청을 받지 않습니다.");
		}
	}
}
