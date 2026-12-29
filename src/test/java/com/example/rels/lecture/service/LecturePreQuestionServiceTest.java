package com.example.rels.lecture.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.request.PreQuestionRequest;
import com.example.rels.domain.lecture.dto.response.PreQuestionResponse;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LecturePreQuestionEntity;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.lecture.repository.LecturePreQuestionRepository;
import com.example.rels.domain.lecture.repository.LectureRepository;
import com.example.rels.domain.lecture.service.LectureAccessValidator;
import com.example.rels.domain.lecture.service.LectureAudience;
import com.example.rels.domain.lecture.service.LecturePreQuestionService;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class LecturePreQuestionServiceTest {

	@Mock
	private LecturePreQuestionRepository preQuestionRepository;

	@Mock
	private LectureEnrollmentRepository lectureEnrollmentRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private LectureRepository lectureRepository;

	@Mock
	private LectureLiveApplicationRepository liveApplicationRepository;

	private LecturePreQuestionService service;

	private UserEntity speaker;
	private UserEntity student;

	@BeforeEach
	void setUp() {
		service = new LecturePreQuestionService(preQuestionRepository,
				new LectureAudience(lectureEnrollmentRepository, liveApplicationRepository), userRepository,
				new LectureAccessValidator(lectureRepository));
		speaker = TestEntityFactory.createUser("speaker@test.com", "speaker", "1000000000", Role.USER, 1L);
		student = TestEntityFactory.createUser("student@test.com", "student", "2000000000", Role.USER, 2L);
	}

	private LectureEntity lecture(LocalDate date, boolean preQuestionEnabled) {
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", speaker, "장소",
				date, LocalTime.NOON, LocalDateTime.of(date.minusDays(1), LocalTime.NOON), 20, 10L);
		lecture.updateSpeakers(Set.of(speaker));
		lecture.updatePreQuestionEnabled(preQuestionEnabled);
		// 수정·삭제는 강연을 질문에서 꺼내 쓰므로 조회하지 않는 테스트도 있다.
		lenient().when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		return lecture;
	}

	private LecturePreQuestionEntity question(LectureEntity lecture, UserEntity author) {
		LecturePreQuestionEntity question = new LecturePreQuestionEntity(lecture, author, "질문");
		TestEntityFactory.setId(question, 100L);
		return question;
	}

	@Test
	@DisplayName("수강 확정된 학생은 강연 시작 전에 사전질문을 쓸 수 있다.")
	void createAllowsEnrolledStudent() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1), true);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L))
				.thenReturn(Optional.of(TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.ENROLLED, 1L)));
		when(userRepository.findById(2L)).thenReturn(Optional.of(student));
		when(preQuestionRepository.save(any(LecturePreQuestionEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

		PreQuestionResponse response = service.create(10L, 2L, new PreQuestionRequest("  질문입니다  "));

		assertEquals("질문입니다", response.content());
	}

	@Test
	@DisplayName("라이브를 신청한 사람도 사전질문을 쓸 수 있다.")
	void createAllowsLiveApplicant() {
		lecture(LocalDate.now().plusDays(1), true);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.empty());
		when(liveApplicationRepository.existsApprovedByLectureIdAndUserId(10L, 2L)).thenReturn(true);
		when(userRepository.findById(2L)).thenReturn(Optional.of(student));
		when(preQuestionRepository.save(any(LecturePreQuestionEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

		assertEquals("질문", service.create(10L, 2L, new PreQuestionRequest("질문")).content());
	}

	@Test
	@DisplayName("대기 중인 학생은 사전질문을 쓸 수 없다.")
	void createRejectsWaitingStudent() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1), true);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L))
				.thenReturn(Optional.of(TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.WAITING, 1L)));

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.create(10L, 2L, new PreQuestionRequest("질문")));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("사전질문을 받지 않는 강연에는 쓸 수 없다.")
	void createRejectsWhenDisabled() {
		lecture(LocalDate.now().plusDays(1), false);

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.create(10L, 2L, new PreQuestionRequest("질문")));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("강연이 시작된 뒤에는 사전질문을 쓸 수 없다.")
	void createRejectsAfterStart() {
		lecture(LocalDate.now().minusDays(1), true);

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.create(10L, 2L, new PreQuestionRequest("질문")));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("연사가 아닌 일반 사용자는 사전질문 목록을 볼 수 없다.")
	void getPreQuestionsRejectsNonSpeaker() {
		lecture(LocalDate.now().plusDays(1), true);

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.getPreQuestions(10L, 2L, Role.USER));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("연사는 사전질문 목록을 본다.")
	void getPreQuestionsAllowsSpeaker() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1), true);
		when(preQuestionRepository.findAllByLectureIdOrderByCreatedAtAscIdAsc(10L)).thenReturn(List.of(question(lecture, student)));
		when(lectureEnrollmentRepository.findUserIdsByLectureIdAndStatus(10L, EnrollmentStatus.ENROLLED)).thenReturn(List.of(2L));

		List<PreQuestionResponse> responses = service.getPreQuestions(10L, 1L, Role.USER);

		assertEquals(1, responses.size());
		assertEquals("student", responses.get(0).authorName());
		assertEquals("2000000000", responses.get(0).authorStudentNumber());
	}

	@Test
	@DisplayName("학번이 없는 작성자(선생님·졸업생)는 학번이 null이다.")
	void authorNameWithoutStudentNumber() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1), true);
		UserEntity teacher = TestEntityFactory.createUser("teacher@test.com", "선생님", null, Role.USER, 4L);

		PreQuestionResponse response = PreQuestionResponse.from(question(lecture, teacher));
		assertEquals("선생님", response.authorName());
		assertNull(response.authorStudentNumber());
	}

	@Test
	@DisplayName("수강을 취소한 학생의 사전질문은 목록에서 뺀다.")
	void getPreQuestionsHidesCanceledStudent() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1), true);
		when(preQuestionRepository.findAllByLectureIdOrderByCreatedAtAscIdAsc(10L)).thenReturn(List.of(question(lecture, student)));
		when(lectureEnrollmentRepository.findUserIdsByLectureIdAndStatus(10L, EnrollmentStatus.ENROLLED)).thenReturn(List.of());

		assertTrue(service.getPreQuestions(10L, 1L, Role.USER).isEmpty());
	}

	@Test
	@DisplayName("사전질문 받기를 끈 뒤에는 고칠 수 없다.")
	void updateRejectsWhenDisabled() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1), false);
		when(preQuestionRepository.findByIdAndLectureId(100L, 10L)).thenReturn(Optional.of(question(lecture, student)));

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.update(10L, 100L, 2L, new PreQuestionRequest("수정")));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("수강을 취소한 뒤에는 사전질문을 고칠 수 없다.")
	void updateRejectsCanceledStudent() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1), true);
		when(preQuestionRepository.findByIdAndLectureId(100L, 10L)).thenReturn(Optional.of(question(lecture, student)));
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.empty());

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.update(10L, 100L, 2L, new PreQuestionRequest("수정")));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("학생회는 강연이 시작된 뒤에도 사전질문을 지울 수 있다.")
	void deleteAllowsAdminAfterStart() {
		LectureEntity lecture = lecture(LocalDate.now().minusDays(1), true);
		LecturePreQuestionEntity question = question(lecture, student);
		when(preQuestionRepository.findByIdAndLectureId(100L, 10L)).thenReturn(Optional.of(question));

		service.delete(10L, 100L, 3L, Role.ADMIN);

		verify(preQuestionRepository).delete(question);
	}

	@Test
	@DisplayName("작성자는 강연이 시작된 뒤에는 사전질문을 지울 수 없다.")
	void deleteRejectsAuthorAfterStart() {
		LectureEntity lecture = lecture(LocalDate.now().minusDays(1), true);
		when(preQuestionRepository.findByIdAndLectureId(100L, 10L)).thenReturn(Optional.of(question(lecture, student)));

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.delete(10L, 100L, 2L, Role.USER));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("본인이 아니면 사전질문을 고칠 수 없다. 학생회도 마찬가지다.")
	void updateRejectsNonAuthor() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1), true);
		when(preQuestionRepository.findByIdAndLectureId(100L, 10L)).thenReturn(Optional.of(question(lecture, student)));

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.update(10L, 100L, 3L, new PreQuestionRequest("수정")));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("강연이 시작된 뒤에는 본인도 사전질문을 고칠 수 없다.")
	void updateRejectsAfterStart() {
		LectureEntity lecture = lecture(LocalDate.now().minusDays(1), true);
		when(preQuestionRepository.findByIdAndLectureId(100L, 10L)).thenReturn(Optional.of(question(lecture, student)));

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.update(10L, 100L, 2L, new PreQuestionRequest("수정")));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("학생회는 다른 사람의 사전질문을 지울 수 있다.")
	void deleteAllowsAdmin() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1), true);
		LecturePreQuestionEntity question = question(lecture, student);
		when(preQuestionRepository.findByIdAndLectureId(100L, 10L)).thenReturn(Optional.of(question));

		service.delete(10L, 100L, 3L, Role.ADMIN);

		verify(preQuestionRepository).delete(question);
	}

	@Test
	@DisplayName("작성자도 학생회도 아니면 사전질문을 지울 수 없다.")
	void deleteRejectsOthers() {
		LectureEntity lecture = lecture(LocalDate.now().plusDays(1), true);
		when(preQuestionRepository.findByIdAndLectureId(100L, 10L)).thenReturn(Optional.of(question(lecture, student)));

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.delete(10L, 100L, 1L, Role.USER));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}
}
