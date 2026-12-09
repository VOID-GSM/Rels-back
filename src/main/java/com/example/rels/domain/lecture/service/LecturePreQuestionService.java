package com.example.rels.domain.lecture.service;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.request.PreQuestionRequest;
import com.example.rels.domain.lecture.dto.response.PreQuestionResponse;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LecturePreQuestionEntity;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LecturePreQuestionRepository;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;

/**
 * 강연 사전질문. 작성·수정·삭제는 강연 시작 전까지만 된다.
 * 목록은 연사와 학생회만 보고, 작성자 학번·이름이 함께 나간다.
 */
@Service
public class LecturePreQuestionService {

	private final LecturePreQuestionRepository preQuestionRepository;
	private final LectureEnrollmentRepository lectureEnrollmentRepository;
	private final UserRepository userRepository;
	private final LectureAccessValidator accessValidator;

	public LecturePreQuestionService(LecturePreQuestionRepository preQuestionRepository,
									 LectureEnrollmentRepository lectureEnrollmentRepository,
									 UserRepository userRepository,
									 LectureAccessValidator accessValidator) {
		this.preQuestionRepository = preQuestionRepository;
		this.lectureEnrollmentRepository = lectureEnrollmentRepository;
		this.userRepository = userRepository;
		this.accessValidator = accessValidator;
	}

	/** 사전질문을 받는 강연에, 수강 신청이 확정(ENROLLED)된 학생만 쓴다. */
	@Transactional
	public PreQuestionResponse create(Long lectureId, Long userId, PreQuestionRequest request) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		if (!lecture.isPreQuestionEnabled()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "사전질문을 받지 않는 강연입니다.");
		}
		validateNotStarted(lecture);
		validateEnrolled(lectureId, userId);
		UserEntity author = userRepository.findById(userId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));

		LecturePreQuestionEntity saved = preQuestionRepository.save(
				new LecturePreQuestionEntity(lecture, author, request.content().trim()));
		return PreQuestionResponse.from(saved);
	}

	/** 연사와 학생회만 본다. 수강을 취소했거나 거절된 학생의 질문은 보여 주지 않는다(다시 확정되면 보인다). */
	@Transactional(readOnly = true)
	public List<PreQuestionResponse> getPreQuestions(Long lectureId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		if (role != Role.ADMIN && !lecture.isSpeaker(userId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "연사 또는 학생회만 사전질문을 볼 수 있습니다.");
		}
		Set<Long> enrolledUserIds = new HashSet<>(
				lectureEnrollmentRepository.findUserIdsByLectureIdAndStatus(lectureId, EnrollmentStatus.ENROLLED));
		return preQuestionRepository.findAllByLectureIdOrderByCreatedAtAscIdAsc(lectureId).stream()
				.filter(preQuestion -> enrolledUserIds.contains(preQuestion.getAuthor().getId()))
				.map(PreQuestionResponse::from)
				.toList();
	}

	/** 작성자가 수정·삭제하려고 자기 질문만 본다. */
	@Transactional(readOnly = true)
	public List<PreQuestionResponse> getMyPreQuestions(Long lectureId, Long userId) {
		accessValidator.requireLecture(lectureId);
		return preQuestionRepository.findAllByLectureIdAndAuthorIdOrderByCreatedAtAscIdAsc(lectureId, userId).stream()
				.map(PreQuestionResponse::from)
				.toList();
	}

	/** 본인만, 사전질문을 받는 동안, 수강 확정 상태로 고친다. */
	@Transactional
	public PreQuestionResponse update(Long lectureId, Long preQuestionId, Long userId, PreQuestionRequest request) {
		LecturePreQuestionEntity preQuestion = requirePreQuestion(lectureId, preQuestionId);
		if (!preQuestion.isWrittenBy(userId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "본인이 작성한 사전질문만 수정할 수 있습니다.");
		}
		if (!preQuestion.getLecture().isPreQuestionEnabled()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "사전질문을 받지 않는 강연입니다.");
		}
		validateNotStarted(preQuestion.getLecture());
		validateEnrolled(lectureId, userId);
		preQuestion.updateContent(request.content().trim());
		preQuestionRepository.flush();
		return PreQuestionResponse.from(preQuestion);
	}

	/** 본인은 강연 시작 전까지 지운다. 학생회는 부적절한 질문을 정리하려고 시작 뒤에도 지운다. */
	@Transactional
	public void delete(Long lectureId, Long preQuestionId, Long userId, Role role) {
		LecturePreQuestionEntity preQuestion = requirePreQuestion(lectureId, preQuestionId);
		if (role != Role.ADMIN && !preQuestion.isWrittenBy(userId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "본인 또는 학생회만 사전질문을 삭제할 수 있습니다.");
		}
		if (role != Role.ADMIN) {
			validateNotStarted(preQuestion.getLecture());
		}
		preQuestionRepository.delete(preQuestion);
	}

	private LecturePreQuestionEntity requirePreQuestion(Long lectureId, Long preQuestionId) {
		return preQuestionRepository.findByIdAndLectureId(preQuestionId, lectureId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "사전질문을 찾을 수 없습니다."));
	}

	private void validateEnrolled(Long lectureId, Long userId) {
		boolean enrolled = lectureEnrollmentRepository.findByLectureIdAndUserId(lectureId, userId)
				.map(enrollment -> enrollment.getStatus() == EnrollmentStatus.ENROLLED)
				.orElse(false);
		if (!enrolled) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "수강 신청이 확정된 학생만 사전질문을 작성·수정할 수 있습니다.");
		}
	}

	private void validateNotStarted(LectureEntity lecture) {
		LocalDateTime start = lecture.getLectureStartDateTime();
		if (start != null && !SchoolTime.now().isBefore(start)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "강연이 시작돼 사전질문을 작성·수정·삭제할 수 없습니다.");
		}
	}
}
