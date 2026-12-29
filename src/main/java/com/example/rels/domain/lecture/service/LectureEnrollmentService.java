package com.example.rels.domain.lecture.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.response.EnrollmentListResponse;
import com.example.rels.domain.lecture.dto.response.EnrollmentResponse;
import com.example.rels.domain.lecture.dto.response.EnrollmentUserResponse;
import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEnrollmentEntity;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureStatus;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;

@Service
public class LectureEnrollmentService {

	private final LectureEnrollmentRepository lectureEnrollmentRepository;
	private final UserRepository userRepository;
	private final LectureTimeValidator timeValidator;
	private final LectureLifecycleHandler lifecycleHandler;
	private final LectureAccessValidator accessValidator;
	private final LectureLiveApplicationRepository liveApplicationRepository;
	private final LectureApplicationPolicy applicationPolicy;
	private final LectureWebNotifications webNotifications;

	public LectureEnrollmentService(LectureEnrollmentRepository lectureEnrollmentRepository,
									UserRepository userRepository,
									LectureTimeValidator timeValidator,
									LectureLifecycleHandler lifecycleHandler,
									LectureAccessValidator accessValidator,
									LectureLiveApplicationRepository liveApplicationRepository,
									LectureApplicationPolicy applicationPolicy,
									LectureWebNotifications webNotifications) {
		this.lectureEnrollmentRepository = lectureEnrollmentRepository;
		this.userRepository = userRepository;
		this.timeValidator = timeValidator;
		this.lifecycleHandler = lifecycleHandler;
		this.accessValidator = accessValidator;
		this.liveApplicationRepository = liveApplicationRepository;
		this.applicationPolicy = applicationPolicy;
		this.webNotifications = webNotifications;
	}

	@Transactional
	public EnrollmentResponse enroll(Long lectureId, Long userId) {
		LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);
		if (lecture.getApprovalStatus() != ApprovalStatus.APPROVED) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "승인된 강연만 수강 신청할 수 있습니다.");
		}
		if (lecture.isLiveOnly()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "라이브 전용 강연은 라이브 신청만 받습니다.");
		}

		LocalDateTime now = SchoolTime.now();

		timeValidator.validateApplicationOpen(lecture, now);
		applicationPolicy.requireRegularWindowOpen(lecture, now, "신청");
		applicationPolicy.requirePrivateBeforeDeadline(lecture, now, "신청");
		// 특별 강연은 마감 뒤 신청을 대기로 받는다. 정규 릴스는 신청 기간 밖이면 위에서 막혀서 여기 오지 않는다.
		boolean isAfterApplicationDeadline = !lecture.isRegular() && isAfterApplicationDeadline(lecture, now);

		lifecycleHandler.refreshLectureLifecycle(lecture, now);
		if (lecture.getStatus() == LectureStatus.CLOSE) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "이미 종료된 강의입니다.");
		}
		LocalDateTime lectureStart = lecture.getLectureStartDateTime();
		if (lectureStart != null && !now.isBefore(lectureStart)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "이미 종료된 강의입니다.");
		}

		UserEntity user = requireUser(userId);
		if (!user.isStudent()) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "선생님·졸업생은 연사로만 참여할 수 있어 수강 신청할 수 없습니다.");
		}
		if (lecture.isSpeaker(userId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "연사자는 자신의 강연에 수강 신청할 수 없습니다.");
		}

		lectureEnrollmentRepository.findByLectureIdAndUserId(lectureId, userId)
				.ifPresent(existing -> {
					throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 신청한 강의입니다.");
				});
		applicationPolicy.validateNoTimeConflict(lecture, userId);

		long enrolledCount = lectureEnrollmentRepository.countByLectureIdAndStatus(lectureId, EnrollmentStatus.ENROLLED);
		long waitingCount = lectureEnrollmentRepository.countByLectureIdAndStatus(lectureId, EnrollmentStatus.WAITING);

		EnrollmentStatus status;
		if (lecture.isPrivate()) {
			// 사설 강연은 개설자가 수락해야 확정된다. 정원은 수락할 때 본다.
			status = EnrollmentStatus.REQUESTED;
		} else {
			boolean isFull = isAfterApplicationDeadline || isCapacityFull(lecture, user, enrolledCount);
			status = isFull ? EnrollmentStatus.WAITING : EnrollmentStatus.ENROLLED;
		}
		// 라이브로만 신청했던 사람이 좌석이 확정되면 라이브 신청은 필요 없어 지운다.
		// 대기가 되면 라이브 신청을 남겨 둬서 계속 볼 수 있고, 나중에 확정될 때 지운다(LectureLifecycleHandler.promote).
		if (status == EnrollmentStatus.ENROLLED) {
			liveApplicationRepository.deleteByLectureIdAndUserId(lectureId, userId);
		}
		LectureEnrollmentEntity savedEnrollment = lectureEnrollmentRepository.save(new LectureEnrollmentEntity(lecture, user, status));
		if (status == EnrollmentStatus.REQUESTED) {
			webNotifications.privateRequestReceived(lecture, user, "좌석");
		}

		if (status == EnrollmentStatus.ENROLLED) {
			lifecycleHandler.refreshLectureLifecycle(lecture, now, enrolledCount + 1);
		}

		long nextEnrolledCount = status == EnrollmentStatus.ENROLLED ? enrolledCount + 1 : enrolledCount;
		long nextWaitingCount = status == EnrollmentStatus.WAITING ? waitingCount + 1 : waitingCount;

		return new EnrollmentResponse(lectureId, status.name(), nextEnrolledCount, nextWaitingCount, savedEnrollment.getRequestedAt());
	}

	private boolean isAfterApplicationDeadline(LectureEntity lecture, LocalDateTime now) {
		return lecture.getApplicationDeadline() != null && now.isAfter(lecture.getApplicationDeadline());
	}

	private boolean isCapacityFull(LectureEntity lecture, UserEntity user, long enrolledCount) {
		Map<Integer, Integer> capacityByGrade = lecture.getCapacityByGrade() == null ? Map.of() : lecture.getCapacityByGrade();
		if (!capacityByGrade.isEmpty()) {
			return isGradeCapacityFull(lecture.getId(), user, capacityByGrade);
		}

		Integer totalCapacity = lecture.getTotalCapacity();
		return totalCapacity != null && totalCapacity > 0 && enrolledCount >= totalCapacity;
	}

	private boolean isGradeCapacityFull(Long lectureId, UserEntity user, Map<Integer, Integer> capacityByGrade) {
		Integer userGrade = lifecycleHandler.extractGradeFromStudentNumber(user.getStudentNumber());
		Integer gradeCapacity = userGrade == null ? null : capacityByGrade.get(userGrade);
		if (gradeCapacity == null) {
			return true;
		}
		return countEnrolledInGrade(lectureId, userGrade) >= gradeCapacity;
	}

	@Transactional
	public EnrollmentResponse cancelEnrollment(Long lectureId, Long userId) {
		LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);
		LocalDateTime now = SchoolTime.now();

		LectureEnrollmentEntity enrollment = lectureEnrollmentRepository.findByLectureIdAndUserId(lectureId, userId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "신청 내역이 없습니다."));

		EnrollmentStatus canceledStatus = enrollment.getStatus();

		if (lecture.isRegular()) {
			// 정규 릴스는 1차·추가 모집 기간에만 취소할 수 있다(대기 취소도 같다).
			applicationPolicy.requireRegularWindowOpen(lecture, now, "신청 취소");
		} else if (canceledStatus == EnrollmentStatus.ENROLLED && isAfterApplicationDeadline(lecture, now)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "신청 마감 후에는 확정된 신청을 취소할 수 없습니다.");
		}

		return removeEnrollment(lecture, enrollment, now);
	}

	/**
	 * 학생회가 다른 사람의 신청을 지운다. 본인 취소와 달리 마감 뒤에도 확정된 신청을 뺄 수 있다.
	 * 대기 자동 승급 규칙은 본인 취소와 같다(특별 강연은 마감 전, 정규 릴스는 1차·추가 모집 기간에만 올린다).
	 */
	@Transactional
	public EnrollmentResponse cancelEnrollmentByAdmin(Long lectureId, Long enrollmentUserId, Role currentUserRole) {
		accessValidator.validateAdmin(currentUserRole);
		LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);

		LectureEnrollmentEntity enrollment = lectureEnrollmentRepository.findByLectureIdAndUserId(lectureId, enrollmentUserId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "신청 내역이 없습니다."));

		return removeEnrollment(lecture, enrollment, SchoolTime.now());
	}

	private EnrollmentResponse removeEnrollment(LectureEntity lecture, LectureEnrollmentEntity enrollment, LocalDateTime now) {
		Long lectureId = lecture.getId();
		EnrollmentStatus canceledStatus = enrollment.getStatus();

		lectureEnrollmentRepository.delete(enrollment);
		lectureEnrollmentRepository.flush();

		if (canceledStatus == EnrollmentStatus.ENROLLED && canPromoteWaiting(lecture, now)) {
			lifecycleHandler.promoteFirstWaitingUser(lecture, now)
					.ifPresent(promoted -> webNotifications.enrollmentPromoted(lecture, promoted.getUser().getId()));
		}

		long enrolledCount = lectureEnrollmentRepository.countByLectureIdAndStatus(lectureId, EnrollmentStatus.ENROLLED);
		long waitingCount = lectureEnrollmentRepository.countByLectureIdAndStatus(lectureId, EnrollmentStatus.WAITING);

		lifecycleHandler.refreshLectureLifecycle(lecture, now, enrolledCount);

		return new EnrollmentResponse(lecture.getId(), "CANCELED", enrolledCount, waitingCount, null);
	}

	private boolean canPromoteWaiting(LectureEntity lecture, LocalDateTime now) {
		return lecture.isRegular()
				? applicationPolicy.isRegularWindowOpen(lecture, now)
				: !isAfterApplicationDeadline(lecture, now);
	}

	private long countEnrolledInGrade(Long lectureId, Integer grade) {
		return lectureEnrollmentRepository.findAllByLectureId(lectureId).stream()
				.filter(e -> e.getStatus() == EnrollmentStatus.ENROLLED)
				.filter(e -> grade.equals(lifecycleHandler.extractGradeFromStudentNumber(e.getUser().getStudentNumber())))
				.count();
	}

	@Transactional(readOnly = true)
	public EnrollmentListResponse getEnrollments(Long lectureId, Long currentUserId, Role currentUserRole) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		accessValidator.validateApprovalVisibility(lecture, currentUserId, currentUserRole);
		List<LectureEnrollmentEntity> allEnrollments = lectureEnrollmentRepository.findAllByLectureId(lectureId);

		List<EnrollmentUserResponse> enrolled = filterEnrollmentsByStatus(allEnrollments, EnrollmentStatus.ENROLLED);
		List<EnrollmentUserResponse> waiting = filterEnrollmentsByStatus(allEnrollments, EnrollmentStatus.WAITING);

		return new EnrollmentListResponse(enrolled, waiting, List.of());
	}

	private List<EnrollmentUserResponse> filterEnrollmentsByStatus(List<LectureEnrollmentEntity> enrollments,
																   EnrollmentStatus status) {
		return enrollments.stream()
				.filter(e -> e.getStatus() == status)
				.map(this::toEnrollmentUserResponse)
				.toList();
	}

	@Transactional
	public EnrollmentResponse decideWaitingEnrollment(Long lectureId, Long enrollmentUserId, Role currentUserRole) {
		accessValidator.validateAdmin(currentUserRole);
		LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);

		LectureEnrollmentEntity enrollment = lectureEnrollmentRepository.findByLectureIdAndUserId(lectureId, enrollmentUserId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "대기 신청 내역이 없습니다."));

		if (enrollment.getStatus() != EnrollmentStatus.WAITING) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "대기 상태의 신청만 수락할 수 있습니다.");
		}

		long enrolledCount = lectureEnrollmentRepository.countByLectureIdAndStatus(lectureId, EnrollmentStatus.ENROLLED);
		long waitingCount = lectureEnrollmentRepository.countByLectureIdAndStatus(lectureId, EnrollmentStatus.WAITING);

		lifecycleHandler.promote(enrollment);
		webNotifications.enrollmentPromoted(lecture, enrollmentUserId);

		lifecycleHandler.refreshLectureLifecycle(lecture, SchoolTime.now(), enrolledCount + 1);

		return new EnrollmentResponse(lectureId, EnrollmentStatus.ENROLLED.name(), enrolledCount + 1, waitingCount - 1, enrollment.getRequestedAt());
	}

	private EnrollmentUserResponse toEnrollmentUserResponse(LectureEnrollmentEntity enrollment) {
		UserEntity user = enrollment.getUser();
		return new EnrollmentUserResponse(
				user.getId(),
				user.getName(),
				user.getStudentNumber(),
				enrollment.getRequestedAt()
		);
	}

	private UserEntity requireUser(Long userId) {
		return userRepository.findById(userId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));
	}
}
