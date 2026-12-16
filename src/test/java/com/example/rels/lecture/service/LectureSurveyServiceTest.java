package com.example.rels.lecture.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.request.SurveyAnswerRequest;
import com.example.rels.domain.lecture.dto.request.SurveyAnswersRequest;
import com.example.rels.domain.lecture.dto.request.SurveyQuestionRequest;
import com.example.rels.domain.lecture.dto.response.SurveyAnswerResponse;
import com.example.rels.domain.lecture.dto.response.SurveyRespondentResponse;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureSurveyAnswerEntity;
import com.example.rels.domain.lecture.entity.LectureSurveyQuestionEntity;
import com.example.rels.domain.lecture.entity.SurveyQuestionType;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.lecture.repository.LectureRepository;
import com.example.rels.domain.lecture.repository.LectureSurveyAnswerRepository;
import com.example.rels.domain.lecture.repository.LectureSurveyQuestionRepository;
import com.example.rels.domain.lecture.service.LectureAccessValidator;
import com.example.rels.domain.lecture.service.LectureAudience;
import com.example.rels.domain.lecture.service.LectureSurveyService;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class LectureSurveyServiceTest {

	@Mock
	private LectureSurveyQuestionRepository questionRepository;

	@Mock
	private LectureSurveyAnswerRepository answerRepository;

	@Mock
	private LectureEnrollmentRepository lectureEnrollmentRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private LectureRepository lectureRepository;

	@Mock
	private LectureLiveApplicationRepository liveApplicationRepository;

	private LectureSurveyService service;
	private UserEntity speaker;
	private UserEntity student;

	@BeforeEach
	void setUp() {
		service = new LectureSurveyService(questionRepository, answerRepository,
				new LectureAudience(lectureEnrollmentRepository, liveApplicationRepository),
				userRepository, new LectureAccessValidator(lectureRepository));
		speaker = TestEntityFactory.createUser("speaker@test.com", "speaker", "1000000000", Role.USER, 1L);
		student = TestEntityFactory.createUser("student@test.com", "이다원", "1213", Role.USER, 2L);
	}

	private LectureEntity lecture(LocalDate date) {
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", speaker, "장소",
				date, LocalTime.NOON, LocalDateTime.of(date.minusDays(1), LocalTime.NOON), 20, 10L);
		lecture.updateSpeakers(Set.of(speaker));
		lenient().when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		return lecture;
	}

	private LectureSurveyQuestionEntity question(LectureEntity lecture, Long id, SurveyQuestionType type, List<String> options) {
		LectureSurveyQuestionEntity question = new LectureSurveyQuestionEntity(lecture);
		question.update(0, type, "질문", options, null, null);
		TestEntityFactory.setId(question, id);
		return question;
	}

	private void enroll(LectureEntity lecture, EnrollmentStatus status) {
		when(lectureEnrollmentRepository.findByLectureIdAndUserIdForUpdate(10L, 2L))
				.thenReturn(Optional.of(TestEntityFactory.createEnrollment(lecture, student, status, 1L)));
	}

	@Test
	@DisplayName("질문을 보내지 않으면(null) 기존 질문을 건드리지 않는다.")
	void syncQuestionsKeepsWhenNull() {
		service.syncQuestions(lecture(LocalDate.now().plusDays(1)), null);

		verifyNoInteractions(questionRepository, answerRepository);
	}

	@Test
	@DisplayName("목록에서 빠진 질문은 지우고, 새 질문은 만든다.")
	@SuppressWarnings("unchecked")
	void syncQuestionsAddsAndRemoves() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1));
		LectureSurveyQuestionEntity old = question(lecture, 100L, SurveyQuestionType.TEXT, List.of());
		when(questionRepository.findAllByLectureIdOrderBySortOrderAscIdAsc(10L)).thenReturn(List.of(old));

		service.syncQuestions(lecture, List.of(
				new SurveyQuestionRequest(null, SurveyQuestionType.SCORE, "자신감", null, "처음 봐요", "자신 있어요")));

		verify(questionRepository).deleteAll(List.of(old));
		ArgumentCaptor<List<LectureSurveyQuestionEntity>> saved = ArgumentCaptor.forClass(List.class);
		verify(questionRepository).saveAll(saved.capture());
		assertEquals(SurveyQuestionType.SCORE, saved.getValue().get(0).getType());
		assertEquals("처음 봐요", saved.getValue().get(0).getMinLabel());
	}

	@Test
	@DisplayName("선택지가 바뀐 질문은 그 질문의 답변만 지운다. 제목만 바뀌면 답변을 둔다.")
	void syncQuestionsClearsAnswersOnlyWhenShapeChanges() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1));
		LectureSurveyQuestionEntity checklist = question(lecture, 100L, SurveyQuestionType.CHECKLIST, List.of("A", "B"));
		LectureSurveyQuestionEntity text = question(lecture, 101L, SurveyQuestionType.TEXT, List.of());
		when(questionRepository.findAllByLectureIdOrderBySortOrderAscIdAsc(10L)).thenReturn(List.of(checklist, text));

		service.syncQuestions(lecture, List.of(
				new SurveyQuestionRequest(100L, SurveyQuestionType.CHECKLIST, "질문", List.of("A", "C"), null, null),
				new SurveyQuestionRequest(101L, SurveyQuestionType.TEXT, "제목만 바꿈", null, null, null)));

		verify(answerRepository).deleteAllByQuestionId(100L);
		verify(answerRepository, never()).deleteAllByQuestionId(101L);
	}

	@Test
	@DisplayName("선택지 없는 체크리스트 질문은 거절한다.")
	void syncQuestionsRejectsEmptyChecklist() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1));

		var exception = assertThrows(ResponseStatusException.class, () -> service.syncQuestions(lecture, List.of(
				new SurveyQuestionRequest(null, SurveyQuestionType.CHECKLIST, "질문", List.of(" "), null, null))));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("다른 강연의 질문 ID로는 고칠 수 없다.")
	void syncQuestionsRejectsUnknownId() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1));

		var exception = assertThrows(ResponseStatusException.class, () -> service.syncQuestions(lecture, List.of(
				new SurveyQuestionRequest(999L, SurveyQuestionType.TEXT, "질문", null, null, null))));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("수강 확정된 학생은 답변을 내고, 비운 답은 저장하지 않는다.")
	void submitStoresAnswers() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1));
		enroll(lecture, EnrollmentStatus.ENROLLED);
		when(questionRepository.findAllByLectureIdOrderBySortOrderAscIdAsc(10L)).thenReturn(List.of(
				question(lecture, 100L, SurveyQuestionType.CHECKLIST, List.of("A", "B")),
				question(lecture, 101L, SurveyQuestionType.SCORE, List.of()),
				question(lecture, 102L, SurveyQuestionType.TEXT, List.of())));
		when(userRepository.findById(2L)).thenReturn(Optional.of(student));
		when(answerRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));

		List<SurveyAnswerResponse> responses = service.submitMyAnswers(10L, 2L, new SurveyAnswersRequest(List.of(
				new SurveyAnswerRequest(100L, List.of("A"), null, null),
				new SurveyAnswerRequest(101L, null, 4, null),
				new SurveyAnswerRequest(102L, null, null, "   "))));

		verify(answerRepository).deleteAllByLectureIdAndUserId(10L, 2L);
		assertEquals(2, responses.size());
		assertEquals(4, responses.get(1).score());
	}

	@Test
	@DisplayName("점수는 1~5점만 받는다.")
	void submitRejectsScoreOutOfRange() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1));
		enroll(lecture, EnrollmentStatus.ENROLLED);
		when(questionRepository.findAllByLectureIdOrderBySortOrderAscIdAsc(10L)).thenReturn(List.of(
				question(lecture, 101L, SurveyQuestionType.SCORE, List.of())));
		when(userRepository.findById(2L)).thenReturn(Optional.of(student));

		var exception = assertThrows(ResponseStatusException.class, () -> service.submitMyAnswers(10L, 2L,
				new SurveyAnswersRequest(List.of(new SurveyAnswerRequest(101L, null, 6, null)))));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("질문에 없는 선택지는 거절한다.")
	void submitRejectsUnknownOption() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1));
		enroll(lecture, EnrollmentStatus.ENROLLED);
		when(questionRepository.findAllByLectureIdOrderBySortOrderAscIdAsc(10L)).thenReturn(List.of(
				question(lecture, 100L, SurveyQuestionType.CHECKLIST, List.of("A", "B"))));
		when(userRepository.findById(2L)).thenReturn(Optional.of(student));

		var exception = assertThrows(ResponseStatusException.class, () -> service.submitMyAnswers(10L, 2L,
				new SurveyAnswersRequest(List.of(new SurveyAnswerRequest(100L, List.of("Z"), null, null)))));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("대기 중인 학생은 답변할 수 없다.")
	void submitRejectsWaitingStudent() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1));
		enroll(lecture, EnrollmentStatus.WAITING);

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.submitMyAnswers(10L, 2L, new SurveyAnswersRequest(List.of())));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("강연이 시작된 뒤에는 답변할 수 없다.")
	void submitRejectsAfterStart() {
		lecture(LocalDate.now().minusDays(1));

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.submitMyAnswers(10L, 2L, new SurveyAnswersRequest(List.of())));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("연사는 사람별로 묶인 답변을 학번 이름과 함께 본다.")
	void getAnswersGroupsByUser() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1));
		LectureSurveyQuestionEntity score = question(lecture, 101L, SurveyQuestionType.SCORE, List.of());
		LectureSurveyQuestionEntity text = question(lecture, 102L, SurveyQuestionType.TEXT, List.of());
		when(answerRepository.findAllByLectureId(10L)).thenReturn(List.of(
				new LectureSurveyAnswerEntity(score, student, null, 3, null),
				new LectureSurveyAnswerEntity(text, student, null, null, "듣고 싶어요")));
		when(lectureEnrollmentRepository.findUserIdsByLectureIdAndStatus(10L, EnrollmentStatus.ENROLLED)).thenReturn(List.of(2L));

		List<SurveyRespondentResponse> responses = service.getAnswers(10L, 1L, Role.USER);

		assertEquals(1, responses.size());
		assertEquals("이다원", responses.get(0).authorName());
		assertEquals("1213", responses.get(0).authorStudentNumber());
		assertEquals(2, responses.get(0).answers().size());
	}

	@Test
	@DisplayName("수강을 취소한 학생의 답변은 목록에서 뺀다.")
	void getAnswersHidesCanceledStudent() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1));
		LectureSurveyQuestionEntity score = question(lecture, 101L, SurveyQuestionType.SCORE, List.of());
		when(answerRepository.findAllByLectureId(10L)).thenReturn(List.of(
				new LectureSurveyAnswerEntity(score, student, null, 3, null)));
		when(lectureEnrollmentRepository.findUserIdsByLectureIdAndStatus(10L, EnrollmentStatus.ENROLLED)).thenReturn(List.of());

		assertTrue(service.getAnswers(10L, 1L, Role.USER).isEmpty());
	}

	@Test
	@DisplayName("선택지 순서만 바꾸거나 선택지를 추가하면 답변을 지우지 않는다.")
	void syncQuestionsKeepsAnswersOnReorderOrAdd() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1));
		LectureSurveyQuestionEntity checklist = question(lecture, 100L, SurveyQuestionType.CHECKLIST, List.of("A", "B"));
		when(questionRepository.findAllByLectureIdOrderBySortOrderAscIdAsc(10L)).thenReturn(List.of(checklist));

		service.syncQuestions(lecture, List.of(
				new SurveyQuestionRequest(100L, SurveyQuestionType.CHECKLIST, "질문", List.of("B", "A", "C"), null, null)));

		verify(answerRepository, never()).deleteAllByQuestionId(any());
		assertEquals(List.of("B", "A", "C"), checklist.getOptions());
	}

	@Test
	@DisplayName("강연이 시작된 뒤 질문을 바꾸면 거절한다.")
	void syncQuestionsRejectsChangeAfterStart() {
		LectureEntity lecture = lecture(LocalDate.now().minusDays(1));
		LectureSurveyQuestionEntity text = question(lecture, 101L, SurveyQuestionType.TEXT, List.of());
		when(questionRepository.findAllByLectureIdOrderBySortOrderAscIdAsc(10L)).thenReturn(List.of(text));

		var exception = assertThrows(ResponseStatusException.class, () -> service.syncQuestions(lecture, List.of()));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		verify(questionRepository, never()).deleteAll(any());
	}

	@Test
	@DisplayName("강연이 시작된 뒤라도 같은 질문 목록을 다시 보내면 통과시키고 아무것도 바꾸지 않는다.")
	void syncQuestionsAllowsSameContentAfterStart() {
		LectureEntity lecture = lecture(LocalDate.now().minusDays(1));
		LectureSurveyQuestionEntity text = question(lecture, 101L, SurveyQuestionType.TEXT, List.of());
		when(questionRepository.findAllByLectureIdOrderBySortOrderAscIdAsc(10L)).thenReturn(List.of(text));

		service.syncQuestions(lecture, List.of(
				new SurveyQuestionRequest(101L, SurveyQuestionType.TEXT, " 질문 ", null, null, null)));

		verify(questionRepository, never()).saveAll(any());
		verifyNoInteractions(answerRepository);
	}

	@Test
	@DisplayName("연사도 학생회도 아니면 답변 목록을 볼 수 없다.")
	void getAnswersRejectsOthers() {
		lecture(LocalDate.now().plusDays(1));

		var exception = assertThrows(ResponseStatusException.class, () -> service.getAnswers(10L, 2L, Role.USER));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}
}
