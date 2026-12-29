package com.example.rels.domain.lecture.service;

import java.util.HashSet;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureLiveApplicationEntity;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;

/**
 * 강연 청중: 좌석 신청이 확정(ENROLLED)된 학생과 라이브 시청 신청이 수락된 사람.
 * 라이브 시청, 사전질문, 연사 질문 답변은 청중만 한다.
 * 좌석 대기(WAITING)와 사설 강연의 수락 대기(좌석 REQUESTED, 라이브 수락 전)는 청중이 아니다.
 */
@Component
public class LectureAudience {

	private final LectureEnrollmentRepository lectureEnrollmentRepository;
	private final LectureLiveApplicationRepository liveApplicationRepository;

	public LectureAudience(LectureEnrollmentRepository lectureEnrollmentRepository,
						   LectureLiveApplicationRepository liveApplicationRepository) {
		this.lectureEnrollmentRepository = lectureEnrollmentRepository;
		this.liveApplicationRepository = liveApplicationRepository;
	}

	public boolean isEnrolled(Long lectureId, Long userId) {
		return lectureEnrollmentRepository.findByLectureIdAndUserId(lectureId, userId)
				.map(enrollment -> enrollment.getStatus() == EnrollmentStatus.ENROLLED)
				.orElse(false);
	}

	public boolean isLiveApplicant(Long lectureId, Long userId) {
		return liveApplicationRepository.existsApprovedByLectureIdAndUserId(lectureId, userId);
	}

	public boolean isMember(Long lectureId, Long userId) {
		return isEnrolled(lectureId, userId) || isLiveApplicant(lectureId, userId);
	}

	/**
	 * 청중인지 보면서 그 사람의 신청 행(좌석 또는 라이브)을 잠근다. 같은 사람의 요청을 차례로 처리할 때 쓴다.
	 * 트랜잭션 안에서 불러야 한다.
	 */
	public boolean lockMembership(Long lectureId, Long userId) {
		boolean enrolled = lectureEnrollmentRepository.findByLectureIdAndUserIdForUpdate(lectureId, userId)
				.map(enrollment -> enrollment.getStatus() == EnrollmentStatus.ENROLLED)
				.orElse(false);
		return enrolled || liveApplicationRepository.findByLectureIdAndUserIdForUpdate(lectureId, userId)
				.filter(LectureLiveApplicationEntity::isApproved)
				.isPresent();
	}

	/** 목록에서 청중이 아니게 된 사람(취소·거절)의 글을 거르는 데 쓴다. */
	public Set<Long> memberIds(Long lectureId) {
		Set<Long> ids = new HashSet<>(
				lectureEnrollmentRepository.findUserIdsByLectureIdAndStatus(lectureId, EnrollmentStatus.ENROLLED));
		ids.addAll(liveApplicationRepository.findUserIdsByLectureId(lectureId));
		return ids;
	}
}
