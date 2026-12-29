package com.example.rels.lecture.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.response.EnrollmentResponse;
import com.example.rels.domain.lecture.dto.response.PrivateLectureRequestResponse;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEnrollmentEntity;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureLiveApplicationEntity;
import com.example.rels.domain.lecture.entity.LectureStatus;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.lecture.repository.LectureRepository;
import com.example.rels.domain.lecture.service.LectureAccessValidator;
import com.example.rels.domain.lecture.service.LectureApplicationPolicy;
import com.example.rels.domain.lecture.service.LectureAudience;
import com.example.rels.domain.lecture.service.LectureEnrollmentService;
import com.example.rels.domain.lecture.service.LectureLifecycleHandler;
import com.example.rels.domain.lecture.service.LectureLiveApplicationService;
import com.example.rels.domain.lecture.service.LecturePrivateRequestService;
import com.example.rels.domain.lecture.service.LectureTimeValidator;
import com.example.rels.domain.lecture.service.LectureWebNotifications;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;

/** 사설 강연: 신청은 수락 대기로 들어가고, 개설자가 수락·거절한다. 1명 이상 수락되면 열린다. */
@ExtendWith(MockitoExtension.class)
class LecturePrivateRequestServiceTest {

	@Mock
	private LectureRepository lectureRepository;

	@Mock
	private LectureEnrollmentRepository lectureEnrollmentRepository;

	@Mock
	private LectureLiveApplicationRepository liveApplicationRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private LectureWebNotifications webNotifications;

	private LectureLifecycleHandler lifecycleHandler;
	private LectureAccessValidator accessValidator;
	private LecturePrivateRequestService service;
	private UserEntity creator;
	private UserEntity student;
	private LectureEntity lecture;

	@BeforeEach
	void setUp() {
		lifecycleHandler = new LectureLifecycleHandler(lectureEnrollmentRepository, liveApplicationRepository);
		accessValidator = new LectureAccessValidator(lectureRepository);
		service = new LecturePrivateRequestService(accessValidator, lectureEnrollmentRepository, liveApplicationRepository, lifecycleHandler, webNotifications);
		creator = TestEntityFactory.createUser("creator@test.com", "개설자", "2101", Role.USER, 1L);
		student = TestEntityFactory.createUser("student@test.com", "학생", "1101", Role.USER, 2L);
		LocalDateTime start = LocalDateTime.now(ZoneId.of("Asia/Seoul")).plusDays(3).withHour(18).withMinute(0).withSecond(0).withNano(0);
		lecture = TestEntityFactory.createLecture("사설", "description", creator, "홈베이스",
				start.toLocalDate(), start.toLocalTime(), start.minusDays(1), 1, 10L);
		lecture.markPrivate();
		// 서비스는 신청 시작 시각을 정하지 않은 사설 강연을 개설 즉시 열린 것으로 저장한다.
		lecture.updateApplicationOpenAt(LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusHours(1));
		lenient().when(lectureRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(lecture));
		lenient().when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
	}

	@Test
	@DisplayName("사설 강연 좌석 신청은 정원과 상관없이 수락 대기(REQUESTED)로 들어간다.")
	void enrollPrivateLectureIsRequested() {
		when(userRepository.findById(2L)).thenReturn(Optional.of(student));
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.empty());
		LectureEnrollmentEntity saved = TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.REQUESTED, 1L);
		when(lectureEnrollmentRepository.save(any(LectureEnrollmentEntity.class))).thenReturn(saved);
		LectureEnrollmentService enrollmentService = new LectureEnrollmentService(lectureEnrollmentRepository, userRepository,
				new LectureTimeValidator(), lifecycleHandler, accessValidator, liveApplicationRepository,
				new LectureApplicationPolicy(new LectureTimeValidator(), lectureEnrollmentRepository, liveApplicationRepository, userRepository), webNotifications);

		EnrollmentResponse response = enrollmentService.enroll(10L, 2L);

		assertEquals("REQUESTED", response.enrollmentStatus());
		ArgumentCaptor<LectureEnrollmentEntity> captor = ArgumentCaptor.forClass(LectureEnrollmentEntity.class);
		verify(lectureEnrollmentRepository).save(captor.capture());
		assertEquals(EnrollmentStatus.REQUESTED, captor.getValue().getStatus());
		verify(liveApplicationRepository, never()).deleteByLectureIdAndUserId(any(), any());
		verify(webNotifications).privateRequestReceived(lecture, student, "좌석");
	}

	@Test
	@DisplayName("사설 강연은 신청 마감이 지나면 좌석 신청을 받지 않는다.")
	void enrollPrivateLectureRejectsAfterDeadline() {
		LocalDateTime start = lecture.getLectureStartDateTime();
		LectureEntity closed = TestEntityFactory.createLecture("사설", "description", creator, "홈베이스",
				start.toLocalDate(), start.toLocalTime(), LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusMinutes(1), 1, 12L);
		closed.markPrivate();
		closed.updateApplicationOpenAt(LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusDays(1));
		when(lectureRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(closed));
		LectureEnrollmentService enrollmentService = new LectureEnrollmentService(lectureEnrollmentRepository, userRepository,
				new LectureTimeValidator(), lifecycleHandler, accessValidator, liveApplicationRepository,
				new LectureApplicationPolicy(new LectureTimeValidator(), lectureEnrollmentRepository, liveApplicationRepository, userRepository), webNotifications);

		var exception = assertThrows(ResponseStatusException.class, () -> enrollmentService.enroll(12L, 2L));

		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
		verify(lectureEnrollmentRepository, never()).save(any());
	}

	@Test
	@DisplayName("사설 강연은 수락된 사람이 모두 취소해 0명이 되면 다시 미확정이 된다.")
	void privateLectureUnconfirmsWhenNobodyLeft() {
		LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
		lecture.markConfirmed(now.minusHours(1));

		lifecycleHandler.refreshLectureLifecycle(lecture, now, 0);

		assertFalse(lecture.isConfirmed());
		assertEquals(LectureStatus.OPEN, lecture.getStatus());
	}

	@Test
	@DisplayName("사설 강연 라이브 신청은 수락 전까지 대기로 저장된다.")
	void livePrivateLectureIsAwaitingApproval() {
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.empty());
		when(userRepository.findById(2L)).thenReturn(Optional.of(student));
		LectureLiveApplicationService liveService = new LectureLiveApplicationService(accessValidator, liveApplicationRepository,
				lectureEnrollmentRepository, userRepository,
				new LectureApplicationPolicy(new LectureTimeValidator(), lectureEnrollmentRepository, liveApplicationRepository, userRepository),
				lifecycleHandler, webNotifications);

		liveService.apply(10L, 2L, Role.USER);

		ArgumentCaptor<LectureLiveApplicationEntity> captor = ArgumentCaptor.forClass(LectureLiveApplicationEntity.class);
		verify(liveApplicationRepository).save(captor.capture());
		assertFalse(captor.getValue().isApproved());
	}

	@Test
	@DisplayName("좌석 신청을 수락하면 확정되고, 1명이라도 수락되면 강연이 열린다.")
	void acceptSeatConfirmsLecture() {
		LectureEnrollmentEntity request = TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.REQUESTED, 1L);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.of(request));
		when(lectureEnrollmentRepository.findAllByLectureId(10L)).thenReturn(List.of(request));
		when(lectureEnrollmentRepository.countByLectureIdAndStatus(10L, EnrollmentStatus.ENROLLED)).thenReturn(1L);

		service.accept(10L, 2L, 1L, Role.USER);

		assertEquals(EnrollmentStatus.ENROLLED, request.getStatus());
		assertTrue(lecture.isConfirmed());
		assertEquals(LectureStatus.CONFIRMED, lecture.getStatus());
		verify(webNotifications).privateRequestAccepted(lecture, 2L, "좌석");
	}

	@Test
	@DisplayName("좌석 정원이 다 찼으면 수락할 수 없다.")
	void acceptSeatRejectsWhenFull() {
		UserEntity other = TestEntityFactory.createUser("o@test.com", "다른학생", "1102", Role.USER, 3L);
		LectureEnrollmentEntity request = TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.REQUESTED, 1L);
		LectureEnrollmentEntity enrolled = TestEntityFactory.createEnrollment(lecture, other, EnrollmentStatus.ENROLLED, 2L);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.of(request));
		when(lectureEnrollmentRepository.findAllByLectureId(10L)).thenReturn(List.of(request, enrolled));

		var exception = assertThrows(ResponseStatusException.class, () -> service.accept(10L, 2L, 1L, Role.USER));

		assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
		assertEquals(EnrollmentStatus.REQUESTED, request.getStatus());
	}

	@Test
	@DisplayName("라이브 신청을 수락하면 볼 수 있게 되고 강연이 열린다.")
	void acceptLiveRequest() {
		LectureLiveApplicationEntity application = new LectureLiveApplicationEntity(lecture, student);
		application.markAwaitingApproval();
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.empty());
		when(liveApplicationRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.of(application));
		when(liveApplicationRepository.countApprovedByLectureId(10L)).thenReturn(1L);

		service.accept(10L, 2L, 1L, Role.USER);

		assertTrue(application.isApproved());
		assertTrue(lecture.isConfirmed());
	}

	@Test
	@DisplayName("거절하면 수락 대기 신청을 지운다.")
	void rejectDeletesRequest() {
		LectureEnrollmentEntity request = TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.REQUESTED, 1L);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.of(request));

		service.reject(10L, 2L, 1L, Role.USER);

		verify(lectureEnrollmentRepository).delete(request);
		verify(webNotifications).privateRequestRejected(lecture, 2L, "좌석");
	}

	@Test
	@DisplayName("개설자나 학생회가 아니면 수락할 수 없고, 사설 강연이 아니면 수락·거절 API를 쓸 수 없다.")
	void acceptRequiresCreatorAndPrivateLecture() {
		var forbidden = assertThrows(ResponseStatusException.class, () -> service.accept(10L, 2L, 99L, Role.USER));
		assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());

		LectureEntity special = TestEntityFactory.createLecture("특별", "description", creator, "장소",
				LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), 20, 11L);
		when(lectureRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(special));
		var notPrivate = assertThrows(ResponseStatusException.class, () -> service.accept(11L, 2L, 1L, Role.USER));
		assertEquals(HttpStatus.BAD_REQUEST, notPrivate.getStatusCode());
	}

	@Test
	@DisplayName("수락 대기 목록은 좌석·라이브 신청을 함께 보여 준다.")
	void getRequestsListsSeatAndLive() {
		UserEntity liveStudent = TestEntityFactory.createUser("l@test.com", "라이브학생", "1103", Role.USER, 4L);
		LectureLiveApplicationEntity application = new LectureLiveApplicationEntity(lecture, liveStudent);
		application.markAwaitingApproval();
		when(lectureEnrollmentRepository.findAllByLectureId(10L)).thenReturn(List.of(
				TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.REQUESTED, 1L)));
		when(liveApplicationRepository.findAllAwaitingByLectureIdWithUser(10L)).thenReturn(List.of(application));

		List<PrivateLectureRequestResponse> requests = service.getRequests(10L, 1L, Role.USER);

		assertEquals(2, requests.size());
		assertEquals(List.of("SEAT", "LIVE").stream().sorted().toList(),
				requests.stream().map(PrivateLectureRequestResponse::type).sorted().toList());
	}

	@Test
	@DisplayName("수락 전 라이브 신청자는 청중이 아니다(라이브 시청·사전질문 불가).")
	void awaitingLiveApplicantIsNotAudience() {
		LectureLiveApplicationEntity application = new LectureLiveApplicationEntity(lecture, student);
		application.markAwaitingApproval();
		when(lectureEnrollmentRepository.findByLectureIdAndUserIdForUpdate(10L, 2L)).thenReturn(Optional.empty());
		when(liveApplicationRepository.findByLectureIdAndUserIdForUpdate(10L, 2L)).thenReturn(Optional.of(application));

		assertFalse(new LectureAudience(lectureEnrollmentRepository, liveApplicationRepository).lockMembership(10L, 2L));
	}
}
