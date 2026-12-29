package com.example.rels.lecture.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.LocalDateTime;
import java.time.ZoneId;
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

import com.example.rels.domain.lecture.dto.response.LiveApplicantResponse;
import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureLiveApplicationEntity;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.lecture.repository.LectureRepository;
import com.example.rels.domain.lecture.service.LectureAccessValidator;
import com.example.rels.domain.lecture.service.LectureApplicationPolicy;
import com.example.rels.domain.lecture.service.LectureLifecycleHandler;
import com.example.rels.domain.lecture.service.LectureLiveApplicationService;
import com.example.rels.domain.lecture.service.LectureTimeValidator;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class LectureLiveApplicationServiceTest {

	private static final ZoneId SCHOOL_ZONE = ZoneId.of("Asia/Seoul");

	@Mock
	private LectureRepository lectureRepository;

	@Mock
	private LectureLiveApplicationRepository liveApplicationRepository;

	@Mock
	private LectureEnrollmentRepository lectureEnrollmentRepository;

	@Mock
	private UserRepository userRepository;

	private LectureLiveApplicationService service;
	private UserEntity speaker;
	private UserEntity student;

	@BeforeEach
	void setUp() {
		service = new LectureLiveApplicationService(new LectureAccessValidator(lectureRepository),
				liveApplicationRepository, lectureEnrollmentRepository, userRepository,
				new LectureApplicationPolicy(new LectureTimeValidator(), lectureEnrollmentRepository, liveApplicationRepository, userRepository),
				new LectureLifecycleHandler(lectureEnrollmentRepository, liveApplicationRepository), mock(com.example.rels.domain.lecture.service.LectureWebNotifications.class));
		speaker = TestEntityFactory.createUser("speaker@test.com", "연사", "3108", Role.USER, 1L);
		student = TestEntityFactory.createUser("student@test.com", "학생", "1101", Role.USER, 2L);
	}

	/** 지금(한국 시간)으로부터 minutesFromNow분 뒤에 시작하는 60분짜리 강연. */
	private LectureEntity lecture(long minutesFromNow, boolean approved) {
		LocalDateTime start = LocalDateTime.now(SCHOOL_ZONE).plusMinutes(minutesFromNow).withSecond(0).withNano(0);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", speaker, "장소",
				start.toLocalDate(), start.toLocalTime(), start.minusDays(1), 20, 10L);
		lecture.updateSpeakers(Set.of(speaker));
		lecture.updateApprovalStatus(approved ? ApprovalStatus.APPROVED : ApprovalStatus.PENDING, null);
		lenient().when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		lenient().when(lectureRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(lecture));
		return lecture;
	}

	@Test
	@DisplayName("승인된 강연에 좌석 신청이 없으면 라이브를 신청할 수 있다.")
	void applySaves() {
		lecture(60 * 24, true);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.empty());
		when(userRepository.findById(2L)).thenReturn(Optional.of(student));

		service.apply(10L, 2L, Role.USER);

		verify(liveApplicationRepository).save(any(LectureLiveApplicationEntity.class));
	}

	@Test
	@DisplayName("좌석이 확정된 학생은 라이브 신청을 할 필요가 없어 거절한다.")
	void applyRejectsEnrolled() {
		LectureEntity lecture = lecture(60 * 24, true);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L))
				.thenReturn(Optional.of(TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.ENROLLED, 1L)));

		var exception = assertThrows(ResponseStatusException.class, () -> service.apply(10L, 2L, Role.USER));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("좌석 대기 중에는 라이브 신청을 할 수 없다.")
	void applyRejectsWaiting() {
		LectureEntity lecture = lecture(60 * 24, true);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L))
				.thenReturn(Optional.of(TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.WAITING, 1L)));

		var exception = assertThrows(ResponseStatusException.class, () -> service.apply(10L, 2L, Role.USER));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		verify(liveApplicationRepository, never()).save(any());
	}

	@Test
	@DisplayName("이미 신청했으면 거절한다.")
	void applyRejectsDuplicate() {
		lecture(60 * 24, true);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.empty());
		when(liveApplicationRepository.existsByLectureIdAndUserId(10L, 2L)).thenReturn(true);

		var exception = assertThrows(ResponseStatusException.class, () -> service.apply(10L, 2L, Role.USER));
		assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
	}

	@Test
	@DisplayName("승인 전 강연이나 끝난 강연은 라이브 신청을 받지 않는다.")
	void applyRejectsUnapprovedOrEnded() {
		lecture(60 * 24, false);
		assertEquals(HttpStatus.BAD_REQUEST,
				assertThrows(ResponseStatusException.class, () -> service.apply(10L, 2L, Role.USER)).getStatusCode());

		lecture(-70, true);
		assertEquals(HttpStatus.BAD_REQUEST,
				assertThrows(ResponseStatusException.class, () -> service.apply(10L, 2L, Role.USER)).getStatusCode());
	}

	@Test
	@DisplayName("학생회는 신청 없이 볼 수 있어서 라이브 신청을 막는다.")
	void applyRejectsAdmin() {
		lecture(60 * 24, true);

		var exception = assertThrows(ResponseStatusException.class, () -> service.apply(10L, 3L, Role.ADMIN));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("연사는 라이브 신청을 할 수 없다.")
	void applyRejectsSpeaker() {
		lecture(60 * 24, true);

		var exception = assertThrows(ResponseStatusException.class, () -> service.apply(10L, 1L, Role.USER));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("라이브 신청을 취소하면 지운다. 신청이 없으면 거절한다.")
	void cancel() {
		LectureEntity lecture = lecture(60 * 24, true);
		LectureLiveApplicationEntity application = new LectureLiveApplicationEntity(lecture, student);
		when(liveApplicationRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.of(application));

		service.cancel(10L, 2L);
		verify(liveApplicationRepository).delete(application);

		when(liveApplicationRepository.findByLectureIdAndUserId(10L, 3L)).thenReturn(Optional.empty());
		assertEquals(HttpStatus.BAD_REQUEST,
				assertThrows(ResponseStatusException.class, () -> service.cancel(10L, 3L)).getStatusCode());
	}

	@Test
	@DisplayName("신청자 목록은 좌석 확정자를 먼저, 라이브 신청자를 다음에 보여 준다.")
	void getApplicants() {
		LectureEntity lecture = lecture(60 * 24, true);
		UserEntity teacher = TestEntityFactory.createUser("teacher@test.com", "선생님", null, Role.USER, 3L);
		when(lectureEnrollmentRepository.findAllByLectureId(10L)).thenReturn(List.of(
				TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.ENROLLED, 1L)));
		when(liveApplicationRepository.findAllByLectureIdWithUser(10L)).thenReturn(List.of(
				new LectureLiveApplicationEntity(lecture, teacher)));

		List<LiveApplicantResponse> applicants = service.getApplicants(10L, 1L, Role.USER);

		assertEquals(2, applicants.size());
		assertTrue(applicants.get(0).enrolled());
		assertEquals("1101", applicants.get(0).studentNumber());
		assertFalse(applicants.get(1).enrolled());
		assertNull(applicants.get(1).studentNumber());
	}

	@Test
	@DisplayName("연사도 학생회도 아니면 신청자 목록을 볼 수 없다.")
	void getApplicantsRejectsOthers() {
		lecture(60 * 24, true);

		var exception = assertThrows(ResponseStatusException.class, () -> service.getApplicants(10L, 2L, Role.USER));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}
}
