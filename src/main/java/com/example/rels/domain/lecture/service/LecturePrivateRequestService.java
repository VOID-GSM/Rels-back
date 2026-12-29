package com.example.rels.domain.lecture.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.response.PrivateLectureRequestResponse;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEnrollmentEntity;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureLiveApplicationEntity;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;

/**
 * 사설 강연의 신청 수락·거절. 사설 강연은 좌석·라이브 신청 모두 개설자(또는 학생회)가 수락해야 확정된다.
 * 거절하면 신청을 지운다(사유는 받지 않는다). 좌석은 정원까지만 수락하고, 라이브는 제한이 없다.
 */
@Service
public class LecturePrivateRequestService {

	private static final String SEAT = "SEAT";
	private static final String LIVE = "LIVE";

	private final LectureAccessValidator accessValidator;
	private final LectureEnrollmentRepository lectureEnrollmentRepository;
	private final LectureLiveApplicationRepository liveApplicationRepository;
	private final LectureLifecycleHandler lifecycleHandler;
	private final LectureWebNotifications webNotifications;

	public LecturePrivateRequestService(LectureAccessValidator accessValidator,
										LectureEnrollmentRepository lectureEnrollmentRepository,
										LectureLiveApplicationRepository liveApplicationRepository,
										LectureLifecycleHandler lifecycleHandler,
										LectureWebNotifications webNotifications) {
		this.accessValidator = accessValidator;
		this.lectureEnrollmentRepository = lectureEnrollmentRepository;
		this.liveApplicationRepository = liveApplicationRepository;
		this.lifecycleHandler = lifecycleHandler;
		this.webNotifications = webNotifications;
	}

	/** 수락 대기 중인 좌석·라이브 신청을 신청 순으로 보여 준다. */
	@Transactional(readOnly = true)
	public List<PrivateLectureRequestResponse> getRequests(Long lectureId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		requirePrivateManager(lecture, userId, role);

		List<PrivateLectureRequestResponse> requests = new ArrayList<>();
		lectureEnrollmentRepository.findAllByLectureId(lectureId).stream()
				.filter(enrollment -> enrollment.getStatus() == EnrollmentStatus.REQUESTED)
				.forEach(enrollment -> requests.add(toResponse(enrollment.getUser(), SEAT, enrollment.getRequestedAt())));
		liveApplicationRepository.findAllAwaitingByLectureIdWithUser(lectureId)
				.forEach(application -> requests.add(toResponse(application.getUser(), LIVE, application.getAppliedAt())));
		requests.sort(Comparator.comparing(PrivateLectureRequestResponse::requestedAt,
				Comparator.nullsLast(Comparator.naturalOrder())));
		return requests;
	}

	/** 좌석 신청이면 정원을 보고 확정하고, 라이브 신청이면 바로 수락한다. 1명 이상 수락되면 강연이 열린다. */
	@Transactional
	public void accept(Long lectureId, Long targetUserId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);
		requirePrivateManager(lecture, userId, role);
		requireNotStarted(lecture);

		Optional<LectureEnrollmentEntity> seatRequest = findSeatRequest(lectureId, targetUserId);
		if (seatRequest.isPresent()) {
			LectureEnrollmentEntity enrollment = seatRequest.get();
			validateSeatAvailable(lecture, enrollment.getUser());
			lifecycleHandler.promote(enrollment);
			webNotifications.privateRequestAccepted(lecture, targetUserId, "좌석");
		} else {
			findLiveRequest(lectureId, targetUserId)
					.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "수락 대기 중인 신청이 없습니다."))
					.approve();
			webNotifications.privateRequestAccepted(lecture, targetUserId, "라이브");
		}
		lifecycleHandler.refreshLectureLifecycle(lecture, SchoolTime.now());
	}

	/** 수락 대기 신청을 지운다. */
	@Transactional
	public void reject(Long lectureId, Long targetUserId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);
		requirePrivateManager(lecture, userId, role);

		Optional<LectureEnrollmentEntity> seatRequest = findSeatRequest(lectureId, targetUserId);
		if (seatRequest.isPresent()) {
			lectureEnrollmentRepository.delete(seatRequest.get());
			webNotifications.privateRequestRejected(lecture, targetUserId, "좌석");
			return;
		}
		LectureLiveApplicationEntity liveRequest = findLiveRequest(lectureId, targetUserId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "수락 대기 중인 신청이 없습니다."));
		liveApplicationRepository.delete(liveRequest);
		webNotifications.privateRequestRejected(lecture, targetUserId, "라이브");
	}

	private void requirePrivateManager(LectureEntity lecture, Long userId, Role role) {
		if (!lecture.isPrivate()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "사설 강연만 신청을 수락·거절할 수 있습니다.");
		}
		accessValidator.validateCreatorOrAdmin(lecture, userId, role);
	}

	private void requireNotStarted(LectureEntity lecture) {
		LocalDateTime start = lecture.getLectureStartDateTime();
		if (start != null && !SchoolTime.now().isBefore(start)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "이미 시작한 강연은 신청을 수락할 수 없습니다.");
		}
	}

	private Optional<LectureEnrollmentEntity> findSeatRequest(Long lectureId, Long userId) {
		return lectureEnrollmentRepository.findByLectureIdAndUserId(lectureId, userId)
				.filter(enrollment -> enrollment.getStatus() == EnrollmentStatus.REQUESTED);
	}

	private Optional<LectureLiveApplicationEntity> findLiveRequest(Long lectureId, Long userId) {
		return liveApplicationRepository.findByLectureIdAndUserId(lectureId, userId)
				.filter(application -> !application.isApproved());
	}

	/** 전체 정원 또는 학년별 정원이 남아 있어야 좌석을 수락할 수 있다. 정원을 정하지 않았으면 제한이 없다. */
	private void validateSeatAvailable(LectureEntity lecture, UserEntity user) {
		List<LectureEnrollmentEntity> enrolled = lectureEnrollmentRepository.findAllByLectureId(lecture.getId()).stream()
				.filter(enrollment -> enrollment.getStatus() == EnrollmentStatus.ENROLLED)
				.toList();
		Map<Integer, Integer> capacityByGrade = lecture.getCapacityByGrade();
		if (!capacityByGrade.isEmpty()) {
			Integer grade = lifecycleHandler.extractGradeFromStudentNumber(user.getStudentNumber());
			Integer gradeCapacity = grade == null ? null : capacityByGrade.get(grade);
			long taken = enrolled.stream()
					.filter(enrollment -> grade != null
							&& grade.equals(lifecycleHandler.extractGradeFromStudentNumber(enrollment.getUser().getStudentNumber())))
					.count();
			if (gradeCapacity == null || taken >= gradeCapacity) {
				throw new ResponseStatusException(HttpStatus.CONFLICT, "이 학생의 학년 정원이 다 찼습니다.");
			}
			return;
		}
		Integer totalCapacity = lecture.getTotalCapacity();
		if (totalCapacity != null && totalCapacity > 0 && enrolled.size() >= totalCapacity) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "좌석 정원이 다 찼습니다.");
		}
	}

	private PrivateLectureRequestResponse toResponse(UserEntity user, String type, LocalDateTime requestedAt) {
		return new PrivateLectureRequestResponse(user.getId(), user.getName(), user.getStudentNumber(), type, requestedAt);
	}
}
