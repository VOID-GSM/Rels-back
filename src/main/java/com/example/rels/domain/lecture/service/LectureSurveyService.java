package com.example.rels.domain.lecture.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.request.SurveyAnswerRequest;
import com.example.rels.domain.lecture.dto.request.SurveyAnswersRequest;
import com.example.rels.domain.lecture.dto.request.SurveyQuestionRequest;
import com.example.rels.domain.lecture.dto.response.SurveyAnswerResponse;
import com.example.rels.domain.lecture.dto.response.SurveyQuestionResponse;
import com.example.rels.domain.lecture.dto.response.SurveyRespondentResponse;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureSurveyAnswerEntity;
import com.example.rels.domain.lecture.entity.LectureSurveyQuestionEntity;
import com.example.rels.domain.lecture.entity.SurveyQuestionType;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureSurveyAnswerRepository;
import com.example.rels.domain.lecture.repository.LectureSurveyQuestionRepository;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;

/**
 * 연사가 만든 질문(체크리스트, 점수, 주관식)과 청자의 답변.
 * 질문은 강연 생성·수정 때 함께 저장한다. 답변은 수강 확정된 학생이 강연 시작 전까지 낸다.
 */
@Service
public class LectureSurveyService {

	static final int MIN_SCORE = 1;
	static final int MAX_SCORE = 5;

	private final LectureSurveyQuestionRepository questionRepository;
	private final LectureSurveyAnswerRepository answerRepository;
	private final LectureEnrollmentRepository lectureEnrollmentRepository;
	private final UserRepository userRepository;
	private final LectureAccessValidator accessValidator;

	public LectureSurveyService(LectureSurveyQuestionRepository questionRepository,
								LectureSurveyAnswerRepository answerRepository,
								LectureEnrollmentRepository lectureEnrollmentRepository,
								UserRepository userRepository,
								LectureAccessValidator accessValidator) {
		this.questionRepository = questionRepository;
		this.answerRepository = answerRepository;
		this.lectureEnrollmentRepository = lectureEnrollmentRepository;
		this.userRepository = userRepository;
		this.accessValidator = accessValidator;
	}

	/**
	 * 강연 생성·수정 때 질문 목록을 요청과 맞춘다. null이면 그대로 두고, 빈 목록이면 모두 지운다.
	 * questionId가 있으면 그 질문을 고치고, 없으면 새로 만들고, 목록에서 빠진 질문은 지운다(답변도 함께 지워진다).
	 * 형식이 바뀌거나 기존 선택지가 빠진 질문은 기존 답변과 맞지 않으므로 그 질문의 답변만 지운다.
	 * 강연이 시작된 뒤에는 받은 답변을 지키려고 질문을 바꿀 수 없다. 같은 목록을 다시 보내는 것은 통과시킨다.
	 */
	@Transactional
	public void syncQuestions(LectureEntity lecture, List<SurveyQuestionRequest> requests) {
		if (requests == null) {
			return;
		}
		Map<Long, LectureSurveyQuestionEntity> existing = questionRepository
				.findAllByLectureIdOrderBySortOrderAscIdAsc(lecture.getId()).stream()
				.collect(Collectors.toMap(LectureSurveyQuestionEntity::getId, Function.identity()));

		Set<Long> kept = new HashSet<>();
		List<QuestionContent> contents = new ArrayList<>();
		boolean changed = false;
		for (int i = 0; i < requests.size(); i++) {
			SurveyQuestionRequest request = requests.get(i);
			QuestionContent content = toContent(i, request);
			if (request.questionId() == null) {
				changed = true;
			} else {
				LectureSurveyQuestionEntity question = existing.get(request.questionId());
				if (question == null || !kept.add(request.questionId())) {
					throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "잘못된 질문 ID입니다: " + request.questionId());
				}
				changed |= !content.sameAs(question);
			}
			contents.add(content);
		}
		changed |= kept.size() != existing.size();
		if (!changed) {
			return;
		}
		if (isStarted(lecture)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "강연이 시작된 뒤에는 질문을 바꿀 수 없습니다.");
		}

		List<LectureSurveyQuestionEntity> toSave = new ArrayList<>();
		for (int i = 0; i < requests.size(); i++) {
			Long questionId = requests.get(i).questionId();
			LectureSurveyQuestionEntity question = questionId == null
					? new LectureSurveyQuestionEntity(lecture)
					: existing.get(questionId);
			if (contents.get(i).applyTo(question) && question.getId() != null) {
				answerRepository.deleteAllByQuestionId(question.getId());
			}
			toSave.add(question);
		}

		List<LectureSurveyQuestionEntity> removed = existing.values().stream()
				.filter(question -> !kept.contains(question.getId()))
				.toList();
		questionRepository.deleteAll(removed);
		questionRepository.saveAll(toSave);
	}

	@Transactional(readOnly = true)
	public List<SurveyQuestionResponse> getQuestions(Long lectureId) {
		return questionRepository.findAllByLectureIdOrderBySortOrderAscIdAsc(lectureId).stream()
				.map(SurveyQuestionResponse::from)
				.toList();
	}

	/** 내 답변을 통째로 바꾼다. 처음 내는 것과 고치는 것을 같은 요청으로 처리한다. */
	@Transactional
	public List<SurveyAnswerResponse> submitMyAnswers(Long lectureId, Long userId, SurveyAnswersRequest request) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		validateNotStarted(lecture);
		// 같은 학생이 동시에 두 번 내면 지우고 다시 넣는 사이에 유니크 제약이 깨지므로, 신청 행을 잠가 차례로 처리한다.
		boolean enrolled = lectureEnrollmentRepository.findByLectureIdAndUserIdForUpdate(lectureId, userId)
				.map(enrollment -> enrollment.getStatus() == EnrollmentStatus.ENROLLED)
				.orElse(false);
		if (!enrolled) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "수강 신청이 확정된 학생만 답변할 수 있습니다.");
		}
		Map<Long, LectureSurveyQuestionEntity> questions = questionRepository
				.findAllByLectureIdOrderBySortOrderAscIdAsc(lectureId).stream()
				.collect(Collectors.toMap(LectureSurveyQuestionEntity::getId, Function.identity()));
		if (questions.isEmpty()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "답변을 받지 않는 강연입니다.");
		}
		UserEntity user = userRepository.findById(userId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));

		Set<Long> answered = new HashSet<>();
		List<LectureSurveyAnswerEntity> answers = new ArrayList<>();
		for (SurveyAnswerRequest answerRequest : request.answers()) {
			LectureSurveyQuestionEntity question = questions.get(answerRequest.questionId());
			if (question == null || !answered.add(answerRequest.questionId())) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "잘못된 질문 ID입니다: " + answerRequest.questionId());
			}
			LectureSurveyAnswerEntity answer = toAnswer(question, user, answerRequest);
			if (answer != null) {
				answers.add(answer);
			}
		}

		answerRepository.deleteAllByLectureIdAndUserId(lectureId, userId);
		return answerRepository.saveAll(answers).stream()
				.map(SurveyAnswerResponse::from)
				.toList();
	}

	@Transactional(readOnly = true)
	public List<SurveyAnswerResponse> getMyAnswers(Long lectureId, Long userId) {
		accessValidator.requireLecture(lectureId);
		return answerRepository.findAllByLectureIdAndUserId(lectureId, userId).stream()
				.map(SurveyAnswerResponse::from)
				.toList();
	}

	/** 연사와 학생회만 본다. 사람별로 묶어서 돌려준다. 수강을 취소했거나 거절된 학생의 답변은 빼고 보여 준다. */
	@Transactional(readOnly = true)
	public List<SurveyRespondentResponse> getAnswers(Long lectureId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		if (role != Role.ADMIN && !lecture.isSpeaker(userId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "연사 또는 학생회만 답변을 볼 수 있습니다.");
		}
		// 답변은 한 번에 통째로 바꾸므로 한 사람의 답은 같은 시각에 저장된다. 그 시각을 제출 시각으로 쓴다.
		Set<Long> enrolledUserIds = new HashSet<>(
				lectureEnrollmentRepository.findUserIdsByLectureIdAndStatus(lectureId, EnrollmentStatus.ENROLLED));
		Map<Long, LectureSurveyAnswerEntity> firstAnswerByUser = new LinkedHashMap<>();
		Map<Long, List<SurveyAnswerResponse>> answersByUser = new LinkedHashMap<>();
		for (LectureSurveyAnswerEntity answer : answerRepository.findAllByLectureId(lectureId)) {
			Long answerUserId = answer.getUser().getId();
			if (!enrolledUserIds.contains(answerUserId)) {
				continue;
			}
			firstAnswerByUser.putIfAbsent(answerUserId, answer);
			answersByUser.computeIfAbsent(answerUserId, id -> new ArrayList<>()).add(SurveyAnswerResponse.from(answer));
		}
		return answersByUser.entrySet().stream()
				.map(entry -> {
					LectureSurveyAnswerEntity first = firstAnswerByUser.get(entry.getKey());
					return SurveyRespondentResponse.of(first.getUser(), first.getCreatedAt(), entry.getValue());
				})
				.toList();
	}

	/** 요청을 저장할 모양으로 정리한다. 형식에 맞지 않는 칸은 버린다. */
	private QuestionContent toContent(int sortOrder, SurveyQuestionRequest request) {
		String title = request.title().trim();
		if (request.type() == SurveyQuestionType.CHECKLIST) {
			List<String> options = cleanOptions(request.options());
			if (options.isEmpty()) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "체크리스트 질문에는 선택지가 하나 이상 필요합니다.");
			}
			return new QuestionContent(sortOrder, request.type(), title, options, null, null);
		}
		if (request.type() == SurveyQuestionType.SCORE) {
			return new QuestionContent(sortOrder, request.type(), title, List.of(),
					blankToNull(request.minLabel()), blankToNull(request.maxLabel()));
		}
		return new QuestionContent(sortOrder, request.type(), title, List.of(), null, null);
	}

	private record QuestionContent(int sortOrder, SurveyQuestionType type, String title, List<String> options,
								   String minLabel, String maxLabel) {

		boolean sameAs(LectureSurveyQuestionEntity question) {
			return question.hasSameContent(sortOrder, type, title, options, minLabel, maxLabel);
		}

		/** 바뀐 값이 기존 답변과 안 맞으면 true. */
		boolean applyTo(LectureSurveyQuestionEntity question) {
			return question.update(sortOrder, type, title, options, minLabel, maxLabel);
		}
	}

	/** 비어 있는 답은 null을 돌려준다(답하지 않은 것으로 본다). */
	private LectureSurveyAnswerEntity toAnswer(LectureSurveyQuestionEntity question, UserEntity user, SurveyAnswerRequest request) {
		return switch (question.getType()) {
			case CHECKLIST -> {
				if (request.selectedOptions() == null || request.selectedOptions().isEmpty()) {
					yield null;
				}
				List<String> selected = request.selectedOptions().stream().distinct().toList();
				if (!question.getOptions().containsAll(selected)) {
					throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "질문에 없는 선택지입니다.");
				}
				yield new LectureSurveyAnswerEntity(question, user, selected, null, null);
			}
			case SCORE -> {
				if (request.score() == null) {
					yield null;
				}
				if (request.score() < MIN_SCORE || request.score() > MAX_SCORE) {
					throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "점수는 1점부터 5점까지입니다.");
				}
				yield new LectureSurveyAnswerEntity(question, user, null, request.score(), null);
			}
			case TEXT -> {
				String text = blankToNull(request.text());
				yield text == null ? null : new LectureSurveyAnswerEntity(question, user, null, null, text);
			}
		};
	}

	private List<String> cleanOptions(List<String> options) {
		if (options == null) {
			return List.of();
		}
		return options.stream()
				.map(String::trim)
				.filter(option -> !option.isEmpty())
				.distinct()
				.toList();
	}

	private String blankToNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}

	private boolean isStarted(LectureEntity lecture) {
		LocalDateTime start = lecture.getLectureStartDateTime();
		return start != null && !SchoolTime.now().isBefore(start);
	}

	private void validateNotStarted(LectureEntity lecture) {
		if (isStarted(lecture)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "강연이 시작돼 답변할 수 없습니다.");
		}
	}
}
