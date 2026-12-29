package com.example.rels.lecture.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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

import com.example.rels.domain.lecture.dto.request.LiveStartRequest;
import com.example.rels.domain.lecture.dto.response.LiveStatusResponse;
import com.example.rels.domain.lecture.dto.response.LiveTokenResponse;
import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LiveMode;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.lecture.repository.LectureRepository;
import com.example.rels.domain.lecture.service.LectureAccessValidator;
import com.example.rels.domain.lecture.service.LectureAudience;
import com.example.rels.domain.lecture.service.LectureLiveService;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;
import com.example.rels.global.livekit.LiveKitClient;

@ExtendWith(MockitoExtension.class)
class LectureLiveServiceTest {

	private static final ZoneId SCHOOL_ZONE = ZoneId.of("Asia/Seoul");

	@Mock
	private LectureRepository lectureRepository;

	@Mock
	private LectureEnrollmentRepository lectureEnrollmentRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private LectureLiveApplicationRepository liveApplicationRepository;

	@Mock
	private LiveKitClient liveKitClient;

	private LectureLiveService service;
	private UserEntity speaker;
	private UserEntity student;

	@BeforeEach
	void setUp() {
		service = new LectureLiveService(new LectureAccessValidator(lectureRepository), lectureRepository,
				new LectureAudience(lectureEnrollmentRepository, liveApplicationRepository), userRepository, liveKitClient);
		speaker = TestEntityFactory.createUser("speaker@test.com", "연사", "3108", Role.USER, 1L);
		student = TestEntityFactory.createUser("student@test.com", "학생", "1101", Role.USER, 2L);
		lenient().when(liveKitClient.isConfigured()).thenReturn(true);
	}

	/** 지금(한국 시간)으로부터 minutesFromNow분 뒤에 시작하는 60분짜리 승인된 강연. */
	private LectureEntity lectureStartingIn(long minutesFromNow) {
		LocalDateTime start = LocalDateTime.now(SCHOOL_ZONE).plusMinutes(minutesFromNow).withSecond(0).withNano(0);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", speaker, "장소",
				start.toLocalDate(), start.toLocalTime(), start.minusDays(1), 20, 10L);
		lecture.updateSpeakers(Set.of(speaker));
		lecture.updateApprovalStatus(ApprovalStatus.APPROVED, null);
		lenient().when(lectureRepository.findById(10L)).thenReturn(Optional.of(lecture));
		lenient().when(lectureRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(lecture));
		return lecture;
	}

	@Test
	@DisplayName("강연 시작 10분 전보다 이르면 라이브를 켤 수 없다.")
	void startRejectsTooEarly() {
		lectureStartingIn(30);

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.start(10L, 1L, new LiveStartRequest(LiveMode.CAM)));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("시작 10분 전부터는 연사가 라이브를 켤 수 있다.")
	void startWithinWindow() {
		LectureEntity lecture = lectureStartingIn(5);

		LiveStatusResponse status = service.start(10L, 1L, new LiveStartRequest(LiveMode.BOTH));

		assertTrue(status.live());
		assertEquals("BOTH", status.mode());
		assertTrue(lecture.isLiveOn());
		assertEquals(lecture.getLectureEndDateTime(), status.endsAt());
	}

	@Test
	@DisplayName("켠 상태에서 다시 켜면 모드만 바뀌고 켠 시각은 그대로다.")
	void startAgainChangesModeOnly() {
		lectureStartingIn(-5);
		LiveStatusResponse first = service.start(10L, 1L, new LiveStartRequest(LiveMode.CAM));

		LiveStatusResponse second = service.start(10L, 1L, new LiveStartRequest(LiveMode.SCREEN));

		assertEquals("SCREEN", second.mode());
		assertEquals(first.startedAt(), second.startedAt());
	}

	@Test
	@DisplayName("연사가 아니면 라이브를 켤 수 없다.")
	void startRejectsNonSpeaker() {
		lectureStartingIn(5);

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.start(10L, 2L, new LiveStartRequest(LiveMode.CAM)));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("강연이 끝난 뒤에는 라이브를 켤 수 없다.")
	void startRejectsAfterEnd() {
		lectureStartingIn(-70);

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.start(10L, 1L, new LiveStartRequest(LiveMode.CAM)));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("라이브 서버 설정이 없으면 켤 수 없다.")
	void startRejectsWhenNotConfigured() {
		lectureStartingIn(5);
		when(liveKitClient.isConfigured()).thenReturn(false);

		var exception = assertThrows(ResponseStatusException.class,
				() -> service.start(10L, 1L, new LiveStartRequest(LiveMode.CAM)));
		assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
	}

	@Test
	@DisplayName("학생회가 라이브를 끄면 방을 닫는다.")
	void endByAdminClosesRoom() {
		LectureEntity lecture = lectureStartingIn(-5);
		lecture.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE));

		LiveStatusResponse status = service.end(10L, 99L, Role.ADMIN);

		assertFalse(status.live());
		assertFalse(lecture.isLiveOn());
		verify(liveKitClient).closeRoom("lecture-10");
	}

	@Test
	@DisplayName("연사도 학생회도 아니면 라이브를 끌 수 없다.")
	void endRejectsOthers() {
		lectureStartingIn(-5);

		var exception = assertThrows(ResponseStatusException.class, () -> service.end(10L, 2L, Role.USER));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("라이브가 꺼져 있으면 토큰을 주지 않는다.")
	void tokenRejectsWhenOff() {
		lectureStartingIn(-5);

		var exception = assertThrows(ResponseStatusException.class, () -> service.issueToken(10L, 2L, Role.USER));
		assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
	}

	@Test
	@DisplayName("수강 확정 학생은 시청 토큰을 받는다.")
	void tokenForEnrolledStudentIsViewOnly() {
		LectureEntity lecture = lectureStartingIn(-5);
		lecture.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE));
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L))
				.thenReturn(Optional.of(TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.ENROLLED, 1L)));
		when(userRepository.findById(2L)).thenReturn(Optional.of(student));
		when(liveKitClient.createJoinToken(eq("lecture-10"), eq("2"), eq("1101 학생"), eq(false), any())).thenReturn("token");
		when(liveKitClient.getUrl()).thenReturn("wss://live.example.com");

		LiveTokenResponse response = service.issueToken(10L, 2L, Role.USER);

		assertFalse(response.canPublish());
		assertEquals("token", response.token());
		assertEquals("wss://live.example.com", response.url());
		// 토큰은 10분만 유효하다(강연 종료가 그보다 늦으므로).
		assertFalse(response.expiresAt().isAfter(LocalDateTime.now(SCHOOL_ZONE).plusMinutes(10)));
	}

	@Test
	@DisplayName("강연 종료가 10분 안이면 토큰은 종료 시각까지만 유효하다.")
	void tokenExpiresAtLectureEnd() {
		LectureEntity lecture = lectureStartingIn(-55);
		lecture.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE));
		when(userRepository.findById(1L)).thenReturn(Optional.of(speaker));
		when(liveKitClient.createJoinToken(anyString(), anyString(), anyString(), eq(true), any())).thenReturn("token");

		assertEquals(lecture.getLectureEndDateTime(), service.issueToken(10L, 1L, Role.USER).expiresAt());
	}

	@Test
	@DisplayName("라이브 중인 강연을 지우면 방을 닫는다.")
	void closeRoomIfLive() {
		LectureEntity lecture = lectureStartingIn(-5);
		service.closeRoomIfLive(lecture);
		verify(liveKitClient, never()).closeRoom(anyString());

		lecture.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE));
		service.closeRoomIfLive(lecture);
		verify(liveKitClient).closeRoom("lecture-10");
	}

	@Test
	@DisplayName("연사는 송출 토큰을 받는다.")
	void tokenForSpeakerCanPublish() {
		LectureEntity lecture = lectureStartingIn(-5);
		lecture.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE));
		when(userRepository.findById(1L)).thenReturn(Optional.of(speaker));
		when(liveKitClient.createJoinToken(anyString(), anyString(), anyString(), eq(true), any())).thenReturn("token");

		assertTrue(service.issueToken(10L, 1L, Role.USER).canPublish());
	}

	@Test
	@DisplayName("대기 중이거나 신청하지 않은 학생은 시청할 수 없다.")
	void tokenRejectsNotEnrolled() {
		LectureEntity lecture = lectureStartingIn(-5);
		lecture.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE));
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L))
				.thenReturn(Optional.of(TestEntityFactory.createEnrollment(lecture, student, EnrollmentStatus.WAITING, 1L)));

		var exception = assertThrows(ResponseStatusException.class, () -> service.issueToken(10L, 2L, Role.USER));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
		verify(liveKitClient, never()).createJoinToken(anyString(), anyString(), anyString(), anyBoolean(), any());
	}

	@Test
	@DisplayName("라이브를 신청한 사람은 좌석이 없어도 시청 토큰을 받는다.")
	void tokenForLiveApplicant() {
		LectureEntity lecture = lectureStartingIn(-5);
		lecture.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE));
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(10L, 2L)).thenReturn(Optional.empty());
		when(liveApplicationRepository.existsApprovedByLectureIdAndUserId(10L, 2L)).thenReturn(true);
		when(userRepository.findById(2L)).thenReturn(Optional.of(student));
		when(liveKitClient.createJoinToken(anyString(), anyString(), anyString(), eq(false), any())).thenReturn("token");

		assertFalse(service.issueToken(10L, 2L, Role.USER).canPublish());
	}

	@Test
	@DisplayName("모드를 보내지 않으면 강연 개설 때 정한 송출 방식으로 켠다.")
	void startUsesLiveModeSetting() {
		LectureEntity lecture = lectureStartingIn(5);
		lecture.updateLiveModeSetting(LiveMode.SCREEN);

		assertEquals("SCREEN", service.start(10L, 1L, null).mode());
		assertEquals("SCREEN", service.start(10L, 1L, new LiveStartRequest(null)).mode());
	}

	@Test
	@DisplayName("학생회는 신청하지 않아도 시청 토큰을 받는다.")
	void tokenForAdmin() {
		LectureEntity lecture = lectureStartingIn(-5);
		lecture.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE));
		UserEntity admin = TestEntityFactory.createUser("admin@test.com", "학생회", "2201", Role.ADMIN, 3L);
		when(userRepository.findById(3L)).thenReturn(Optional.of(admin));
		when(liveKitClient.createJoinToken(anyString(), anyString(), anyString(), eq(false), any())).thenReturn("token");

		assertFalse(service.issueToken(10L, 3L, Role.ADMIN).canPublish());
	}

	@Test
	@DisplayName("자동 종료 10분 전부터 endingSoon이 true다.")
	void statusEndingSoon() {
		LectureEntity lecture = lectureStartingIn(-55);
		lecture.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE));

		LiveStatusResponse status = service.getStatus(10L, 2L, Role.USER);

		assertTrue(status.live());
		assertTrue(status.endingSoon());
	}

	@Test
	@DisplayName("종료 시각이 지난 라이브는 꺼진 것으로 보인다.")
	void statusOffAfterEnd() {
		LectureEntity lecture = lectureStartingIn(-70);
		lecture.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE).minusMinutes(20));

		assertFalse(service.getStatus(10L, 2L, Role.USER).live());
	}

	@Test
	@DisplayName("라이브 중에 일정을 뒤로 미루면 바로 꺼진 것으로 보고 토큰도 주지 않는다.")
	void rescheduledLiveIsOff() {
		LectureEntity lecture = lectureStartingIn(-5);
		lecture.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE));
		LocalDateTime nextWeek = LocalDateTime.now(SCHOOL_ZONE).plusDays(7);
		lecture.updateAllDetails("title", "description", null, 20, "장소",
				nextWeek.toLocalDate(), nextWeek.toLocalTime(), nextWeek.minusDays(1));

		assertFalse(service.getStatus(10L, 2L, Role.USER).live());
		var exception = assertThrows(ResponseStatusException.class, () -> service.issueToken(10L, 1L, Role.USER));
		assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

		when(lectureRepository.findAllByLiveOnTrue()).thenReturn(List.of(lecture));
		assertEquals(1, service.endExpiredLives());
		assertFalse(lecture.isLiveOn());
	}

	@Test
	@DisplayName("라이브 중에 승인이 취소(승인 대기로 되돌림)되면 토큰을 주지 않고 스케줄러가 끈다.")
	void unapprovedLiveIsOff() {
		LectureEntity lecture = lectureStartingIn(-5);
		lecture.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE));
		lecture.updateApprovalStatus(ApprovalStatus.PENDING, null);

		var exception = assertThrows(ResponseStatusException.class, () -> service.issueToken(10L, 1L, Role.ADMIN));
		assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

		when(lectureRepository.findAllByLiveOnTrue()).thenReturn(List.of(lecture));
		assertEquals(1, service.endExpiredLives());
		assertFalse(lecture.isLiveOn());
		verify(liveKitClient).closeRoom("lecture-10");
	}

	@Test
	@DisplayName("스케줄러는 종료 시각이 지난 라이브만 끄고 방을 닫는다.")
	void endExpiredLives() {
		LectureEntity expired = lectureStartingIn(-70);
		expired.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE).minusMinutes(20));
		LectureEntity running = TestEntityFactory.createLecture("running", "description", speaker, "장소",
				LocalDateTime.now(SCHOOL_ZONE).toLocalDate(), LocalDateTime.now(SCHOOL_ZONE).minusMinutes(5).toLocalTime(),
				LocalDateTime.now(SCHOOL_ZONE).minusDays(1), 20, 11L);
		running.updateApprovalStatus(ApprovalStatus.APPROVED, null);
		running.startLive(LiveMode.CAM, LocalDateTime.now(SCHOOL_ZONE));
		when(lectureRepository.findAllByLiveOnTrue()).thenReturn(List.of(expired, running));

		int ended = service.endExpiredLives();

		assertEquals(1, ended);
		assertFalse(expired.isLiveOn());
		assertTrue(running.isLiveOn());
		verify(liveKitClient).closeRoom("lecture-10");
		verify(liveKitClient, never()).closeRoom("lecture-11");
	}
}
