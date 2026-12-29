package com.example.rels.lecture.service;

import com.example.rels.domain.lecture.dto.request.LectureCreateRequest;
import com.example.rels.domain.lecture.dto.request.LectureApprovalRequest;
import com.example.rels.domain.lecture.dto.request.LectureUpdateRequest;
import com.example.rels.domain.lecture.dto.response.LectureDetailResponse;
import com.example.rels.domain.lecture.dto.response.LectureSummaryResponse;
import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.entity.LectureStatus;
import com.example.rels.domain.lecture.repository.LectureEnrollmentCountProjection;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
import com.example.rels.domain.lecture.repository.LectureMaterialRepository;
import com.example.rels.domain.lecture.repository.LectureRepository;
import com.example.rels.domain.lecture.service.LectureAccessValidator;
import com.example.rels.domain.lecture.service.LectureApplicationPolicy;
import com.example.rels.domain.lecture.service.LectureDiscordEvents;
import com.example.rels.domain.lecture.service.LectureLifecycleHandler;
import com.example.rels.domain.lecture.service.LectureLiveService;
import com.example.rels.domain.lecture.service.LectureMaterialStorage;
import com.example.rels.domain.lecture.service.LectureService;
import com.example.rels.domain.lecture.service.LectureSurveyService;
import com.example.rels.domain.lecture.service.LectureTimeValidator;
import com.example.rels.domain.lecture.service.WeeklySchedule;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;
import com.example.rels.global.discord.DiscordEventType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LectureServiceTest {

	@Mock
	private LectureRepository lectureRepository;

	@Mock
	private LectureEnrollmentRepository lectureEnrollmentRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private LectureTimeValidator timeValidator;

	@Mock
	private LectureDiscordEvents discordEvents;

	@Mock
	private LectureMaterialRepository lectureMaterialRepository;

	@Mock
	private LectureMaterialStorage materialStorage;

	@Mock
	private LectureSurveyService surveyService;

	@Mock
	private LectureLiveService lectureLiveService;

	@Mock
	private LectureLiveApplicationRepository liveApplicationRepository;

	private LectureLifecycleHandler lifecycleHandler;

	private LectureService lectureService;

	/** 요일과 상관없이 테스트가 돌도록 모든 요일에 개설할 수 있는 주간 일정. 나머지 값은 운영 기본값과 같다. */
	private static WeeklySchedule scheduleWithCreationDays(String creationDays) {
		return new WeeklySchedule(creationDays, "THURSDAY 16:20", "FRIDAY 16:20", "MONDAY 16:20", "TUESDAY 19:30", 110, 120);
	}

	private static final String ALL_DAYS = Arrays.stream(DayOfWeek.values()).map(Enum::name).collect(Collectors.joining(","));

	@BeforeEach
	void setUp() {
		lectureService = newService(scheduleWithCreationDays(ALL_DAYS));
	}

	private LectureService newService(WeeklySchedule weeklySchedule) {
		lifecycleHandler = new LectureLifecycleHandler(lectureEnrollmentRepository, liveApplicationRepository);
		return new LectureService(
				lectureRepository,
				lectureEnrollmentRepository,
				userRepository,
				timeValidator,
				lifecycleHandler,
				new LectureAccessValidator(lectureRepository),
				discordEvents,
				lectureMaterialRepository,
				materialStorage,
				surveyService,
				lectureLiveService,
				liveApplicationRepository,
				weeklySchedule,
				new LectureApplicationPolicy(new LectureTimeValidator(), lectureEnrollmentRepository, liveApplicationRepository, userRepository), mock(com.example.rels.domain.lecture.service.LectureWebNotifications.class));
	}

	@Test
	@DisplayName("강연 목록 조회 시 벌크 집계 쿼리를 사용하여 수강 신청 건수를 가져온다.")
	void getLecturesUsesBulkEnrollmentCounts() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);

		LectureEntity firstLecture = TestEntityFactory.createLecture("title1", "description1", creator, "장소1", LocalDate.now(), LocalTime.NOON, LocalDateTime.now().plusDays(1), null, 11L);
		LectureEntity secondLecture = TestEntityFactory.createLecture("title2", "description2", creator, "장소2", LocalDate.now(), LocalTime.NOON, LocalDateTime.now().plusDays(1), null, 12L);

		Pageable pageable = PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "createdAt"));
		when(lectureRepository.findVisibleToUser(eq(ApprovalStatus.APPROVED), eq(2L), any()))
				.thenReturn(new PageImpl<>(List.of(firstLecture, secondLecture), pageable, 2));

		LectureEnrollmentCountProjection projection1_enrolled = mock(LectureEnrollmentCountProjection.class);
		when(projection1_enrolled.getLectureId()).thenReturn(11L);
		when(projection1_enrolled.getStatus()).thenReturn(EnrollmentStatus.ENROLLED);
		when(projection1_enrolled.getEnrollmentCount()).thenReturn(3L);

		LectureEnrollmentCountProjection projection1_waiting = mock(LectureEnrollmentCountProjection.class);
		when(projection1_waiting.getLectureId()).thenReturn(11L);
		when(projection1_waiting.getStatus()).thenReturn(EnrollmentStatus.WAITING);
		when(projection1_waiting.getEnrollmentCount()).thenReturn(1L);

		LectureEnrollmentCountProjection projection2_enrolled = mock(LectureEnrollmentCountProjection.class);
		when(projection2_enrolled.getLectureId()).thenReturn(12L);
		when(projection2_enrolled.getStatus()).thenReturn(EnrollmentStatus.ENROLLED);
		when(projection2_enrolled.getEnrollmentCount()).thenReturn(0L);

		LectureEnrollmentCountProjection projection2_waiting = mock(LectureEnrollmentCountProjection.class);
		when(projection2_waiting.getLectureId()).thenReturn(12L);
		when(projection2_waiting.getStatus()).thenReturn(EnrollmentStatus.WAITING);
		when(projection2_waiting.getEnrollmentCount()).thenReturn(0L);

		when(lectureEnrollmentRepository.countEnrollmentsByLectureIds(List.of(11L, 12L)))
				.thenReturn(List.of(projection1_enrolled, projection1_waiting, projection2_enrolled, projection2_waiting));

		Page<LectureSummaryResponse> lectures = lectureService.getLectures(pageable, 2L);

		assertEquals(2, lectures.getTotalElements());
		assertEquals(2, lectures.getContent().size());
		assertEquals(3L, lectures.getContent().get(0).enrolledCount());
		assertEquals(1L, lectures.getContent().get(0).waitingCount());
		assertEquals(0L, lectures.getContent().get(1).enrolledCount());
		assertEquals(0L, lectures.getContent().get(1).waitingCount());

		verifyNoInteractions(userRepository);
	}

	@Test
	@DisplayName("종료된 강연을 목록 조회할 때 CLOSE 상태로 표시한다.")
	void getLecturesMarksEndedLectureAsClosed() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity endedLecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().minusDays(1), LocalTime.NOON, LocalDateTime.now().plusDays(1), null, 11L);

		Pageable pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt"));
		when(lectureRepository.findVisibleToUser(eq(ApprovalStatus.APPROVED), eq(2L), any()))
				.thenReturn(new PageImpl<>(List.of(endedLecture), pageable, 1));

		LectureEnrollmentCountProjection projection_enrolled = mock(LectureEnrollmentCountProjection.class);
		when(projection_enrolled.getLectureId()).thenReturn(11L);
		when(projection_enrolled.getStatus()).thenReturn(EnrollmentStatus.ENROLLED);
		when(projection_enrolled.getEnrollmentCount()).thenReturn(0L);

		LectureEnrollmentCountProjection projection_waiting = mock(LectureEnrollmentCountProjection.class);
		when(projection_waiting.getLectureId()).thenReturn(11L);
		when(projection_waiting.getStatus()).thenReturn(EnrollmentStatus.WAITING);
		when(projection_waiting.getEnrollmentCount()).thenReturn(0L);

		when(lectureEnrollmentRepository.countEnrollmentsByLectureIds(List.of(11L)))
				.thenReturn(List.of(projection_enrolled, projection_waiting));

		Page<LectureSummaryResponse> lectures = lectureService.getLectures(pageable, 2L);

		assertEquals(LectureStatus.CLOSE.name(), lectures.getContent().get(0).lectureStatus());
	}

	@Test
	@DisplayName("종료된 강연을 상세 조회할 때 CLOSE 상태로 표시한다.")
	void getLectureDetailMarksEndedLectureAsClosed() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity endedLecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().minusDays(1), LocalTime.NOON, LocalDateTime.now().plusDays(1), null, 11L);

		when(lectureRepository.findById(11L)).thenReturn(Optional.of(endedLecture));
		when(lectureEnrollmentRepository.countByLectureIdAndStatus(11L, EnrollmentStatus.ENROLLED)).thenReturn(0L);
		when(lectureEnrollmentRepository.countByLectureIdAndStatus(11L, EnrollmentStatus.WAITING)).thenReturn(0L);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(11L, 2L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.getLectureDetail(11L, 2L, Role.USER);

		assertEquals(LectureStatus.CLOSE.name(), response.lectureStatus());
		assertEquals(LectureStatus.CLOSE, endedLecture.getStatus());
	}

	@Test
	@DisplayName("상세 조회는 계산한 상태를 응답에만 담고 엔티티 상태는 바꾸지 않는다.")
	void getLectureDetailDoesNotMutateLectureStatus() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(7), LocalTime.NOON, LocalDateTime.now().plusDays(1), 20, 11L);

		when(lectureRepository.findById(11L)).thenReturn(Optional.of(lecture));
		when(lectureEnrollmentRepository.countByLectureIdAndStatus(11L, EnrollmentStatus.ENROLLED)).thenReturn(10L);
		when(lectureEnrollmentRepository.countByLectureIdAndStatus(11L, EnrollmentStatus.WAITING)).thenReturn(0L);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(11L, 2L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.getLectureDetail(11L, 2L, Role.USER);

		assertEquals(LectureStatus.CONFIRMED.name(), response.lectureStatus());
		assertEquals(LectureStatus.OPEN, lecture.getStatus());
		verify(lectureEnrollmentRepository, times(1)).countByLectureIdAndStatus(11L, EnrollmentStatus.ENROLLED);
	}

	@Test
	@DisplayName("목록 조회는 계산한 상태를 응답에만 담고 엔티티 상태는 바꾸지 않는다.")
	void getLecturesDoesNotMutateLectureStatus() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(7), LocalTime.NOON, LocalDateTime.now().plusDays(1), 20, 11L);

		Pageable pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt"));
		when(lectureRepository.findAllByApprovalStatusOrderByCreatedAtDesc(eq(ApprovalStatus.APPROVED), any()))
				.thenReturn(new PageImpl<>(List.of(lecture), pageable, 1));

		LectureEnrollmentCountProjection projection = mock(LectureEnrollmentCountProjection.class);
		when(projection.getLectureId()).thenReturn(11L);
		when(projection.getStatus()).thenReturn(EnrollmentStatus.ENROLLED);
		when(projection.getEnrollmentCount()).thenReturn(10L);
		when(lectureEnrollmentRepository.countEnrollmentsByLectureIds(List.of(11L))).thenReturn(List.of(projection));

		Page<LectureSummaryResponse> lectures = lectureService.getLectures(pageable, null);

		assertEquals(LectureStatus.CONFIRMED.name(), lectures.getContent().get(0).lectureStatus());
		assertEquals(LectureStatus.OPEN, lecture.getStatus());
	}

	@Test
	@DisplayName("전체 정원과 학년별 정원을 동시에 설정하면 거절한다.")
	void createLectureRejectsTotalAndGradeCapacityTogether() {
		LocalDateTime deadline = LocalDateTime.now().plusHours(12);
		var request = new LectureCreateRequest("title", "description", Map.of(1, 10), 20, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, deadline, null, Set.of(), null, null, null, null, null, null, null, null);

		var exception = assertThrows(ResponseStatusException.class, () -> lectureService.createLecture(1L, request));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("정원이 30명을 초과하더라도 생성을 허용한다.")
	void createLectureAllowsCapacityAboveThirty() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.ADMIN, 1L);

		LocalDateTime deadline = LocalDateTime.now().plusHours(12);
		var request = new LectureCreateRequest("title", "description", null, 31, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, deadline, null, Set.of(), null, null, null, null, null, null, null, null);

		when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
		doNothing().when(timeValidator).validateApplicationDeadline(any(), any(), any());
		when(lectureRepository.save(any(LectureEntity.class))).thenAnswer(invocation -> {
			LectureEntity lecture = invocation.getArgument(0);
			TestEntityFactory.setId(lecture, 1L);
			return lecture;
		});
		when(lectureEnrollmentRepository.countByLectureIdAndStatus(1L, EnrollmentStatus.ENROLLED)).thenReturn(0L);
		when(lectureEnrollmentRepository.countByLectureIdAndStatus(1L, EnrollmentStatus.WAITING)).thenReturn(0L);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.createLecture(1L, request);

		assertEquals(31, response.totalCapacity());
	}

	@Test
	@DisplayName("관리자는 타인의 강연을 수정할 수 있다.")
	void updateLectureAllowsAdminToModifyOtherUserLecture() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusDays(1), 20, 1L);

		LocalDateTime deadline = LocalDateTime.now().plusHours(12);
		LectureUpdateRequest request = new LectureUpdateRequest("updated title", "updated description", null, 20, "updated 장소", LocalDate.now().plusDays(2), LocalTime.NOON, deadline, null, Set.of(), null, null, null, null, null, null, null);

		doNothing().when(timeValidator).validateApplicationDeadline(any(), any(), any());
		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));
		when(lectureEnrollmentRepository.countByLectureIdAndStatus(1L, EnrollmentStatus.ENROLLED)).thenReturn(0L);
		when(lectureEnrollmentRepository.countByLectureIdAndStatus(1L, EnrollmentStatus.WAITING)).thenReturn(0L);
		when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 2L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.updateLecture(1L, 2L, Role.ADMIN, request);

		assertEquals("updated title", response.title());
		assertEquals("updated description", response.description());
	}

	@Test
	@DisplayName("신청한 학생이 있으면 신청 시작 시각을 바꿀 수 없다.")
	void updateLectureRejectsOpenTimeChangeAfterEnrollments() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), 20, 1L);

		LectureUpdateRequest request = new LectureUpdateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), LocalDateTime.now().plusDays(1), Set.of(), null, null, null, null, null, null, null);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));
		when(lectureEnrollmentRepository.existsByLectureId(1L)).thenReturn(true);

		var exception = assertThrows(ResponseStatusException.class, () -> lectureService.updateLecture(1L, 1L, Role.USER, request));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		assertNull(lecture.getApplicationOpenAt());
	}

	@Test
	@DisplayName("신청 시작 시각을 그대로 보내면 이미 지난 시각이어도 다시 검사하지 않는다.")
	void updateLectureKeepsUnchangedPastOpenTime() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), 20, 1L);
		LocalDateTime pastOpenAt = LocalDateTime.of(2026, 1, 1, 9, 0);
		lecture.updateApplicationOpenAt(pastOpenAt);

		LectureUpdateRequest request = new LectureUpdateRequest("new title", "description", null, 20, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), pastOpenAt, Set.of(), null, null, null, null, null, null, null);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);
		lenient().when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.updateLecture(1L, 1L, Role.USER, request);

		assertEquals(pastOpenAt, response.applicationOpenAt());
		verify(lectureEnrollmentRepository, never()).existsByLectureId(any());
		verify(timeValidator, never()).validateNewApplicationOpenAt(any(), any());
	}

	@Test
	@DisplayName("신청 전이면 신청 시작 시각을 바꿀 수 있고, 새 시각은 미래인지 검사한다.")
	void updateLectureChangesOpenTimeBeforeEnrollments() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), 20, 1L);
		LocalDateTime newOpenAt = LocalDateTime.now().plusDays(1);

		LectureUpdateRequest request = new LectureUpdateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), newOpenAt, Set.of(), null, null, null, null, null, null, null);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));
		when(lectureEnrollmentRepository.existsByLectureId(1L)).thenReturn(false);
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);
		lenient().when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.updateLecture(1L, 1L, Role.USER, request);

		assertEquals(newOpenAt, response.applicationOpenAt());
		verify(timeValidator).validateNewApplicationOpenAt(eq(newOpenAt), any());
	}

	@Test
	@DisplayName("일반 사용자가 타인의 강연을 수정하려고 하면 예외가 발생한다.")
	void updateLectureRejectsUserFromModifyingOtherUserLecture() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusDays(1), 20, 1L);

		LocalDateTime deadline = LocalDateTime.now().plusHours(12);
		LectureUpdateRequest request = new LectureUpdateRequest("updated title", "updated description", null, 20, "updated 장소", LocalDate.now().plusDays(2), LocalTime.NOON, deadline, null, Set.of(), null, null, null, null, null, null, null);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));

		var exception = assertThrows(ResponseStatusException.class, () -> lectureService.updateLecture(1L, 2L, Role.USER, request));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("관리자는 타인의 강연을 삭제할 수 있다.")
	void deleteLectureAllowsAdminToDeleteOtherUserLecture() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusDays(1), 20, 1L);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));

		lectureService.deleteLecture(1L, 2L, Role.ADMIN);

		verify(lectureEnrollmentRepository).deleteByLectureId(1L);
		verify(lectureRepository).delete(lecture);
		verify(lectureLiveService).closeRoomIfLive(lecture);
	}

	@Test
	@DisplayName("일반 사용자가 타인의 강연을 삭제하려고 하면 예외가 발생한다.")
	void deleteLectureRejectsUserFromDeletingOtherUserLecture() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusDays(1), 20, 1L);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));

		var exception = assertThrows(ResponseStatusException.class, () -> lectureService.deleteLecture(1L, 2L, Role.USER));
		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
	}

	@Test
	@DisplayName("강연 승인은 강연에 락을 걸고 조회한다.")
	void updateLectureApprovalLocksLecture() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusDays(1), 20, 1L);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));

		lectureService.updateLectureApproval(1L, Role.ADMIN, new LectureApprovalRequest(ApprovalStatus.APPROVED, null));

		assertEquals(ApprovalStatus.APPROVED, lecture.getApprovalStatus());
		verify(lectureRepository, never()).findById(anyLong());
	}

	@Test
	@DisplayName("관리자가 아니면 강연을 조회하기 전에 승인 요청을 거절한다.")
	void updateLectureApprovalRejectsNonAdminBeforeLoadingLecture() {
		var exception = assertThrows(ResponseStatusException.class,
				() -> lectureService.updateLectureApproval(1L, Role.USER, new LectureApprovalRequest(ApprovalStatus.APPROVED, null)));

		assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
		verifyNoInteractions(lectureRepository);
	}

	@Test
	@DisplayName("강연 진행 시간은 60분 또는 120분이 아니면 거절한다.")
	void createLectureRejectsInvalidDuration() {
		LocalDateTime deadline = LocalDateTime.now().plusHours(12);
		var request = new LectureCreateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, deadline, null, Set.of(), 90, null, null, null, null, null, null, null);

		var exception = assertThrows(ResponseStatusException.class, () -> lectureService.createLecture(1L, request));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("강연 생성 시 진행 시간 120분을 저장한다.")
	void createLectureStoresTwoHourDuration() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.ADMIN, 1L);
		var request = new LectureCreateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusHours(12), null, Set.of(), 120, null, null, null, null, null, null, null);

		when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
		when(lectureRepository.save(any(LectureEntity.class))).thenAnswer(invocation -> {
			LectureEntity lecture = invocation.getArgument(0);
			TestEntityFactory.setId(lecture, 1L);
			return lecture;
		});
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);
		lenient().when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.createLecture(1L, request);

		assertEquals(120, response.durationMinutes());
		assertEquals(LocalDate.now().plusDays(1).atTime(14, 0), response.lectureEndDateTime());
	}

	@Test
	@DisplayName("강연 수정 시 진행 시간을 보내지 않으면 기존 값을 유지한다.")
	void updateLectureKeepsDurationWhenNull() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), 20, 1L);
		lecture.updateDurationMinutes(120);
		LectureUpdateRequest request = new LectureUpdateRequest("new title", "description", null, 20, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), null, Set.of(), null, null, null, null, null, null, null);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);
		lenient().when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.updateLecture(1L, 1L, Role.USER, request);

		assertEquals(120, response.durationMinutes());
	}

	@Test
	@DisplayName("강연 시작 전에는 진행 시간을 120분으로 바꿀 수 있다.")
	void updateLectureChangesDurationBeforeStart() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), 20, 1L);
		LectureUpdateRequest request = new LectureUpdateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), null, Set.of(), 120, null, null, null, null, null, null);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);
		lenient().when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.updateLecture(1L, 1L, Role.USER, request);

		assertEquals(120, response.durationMinutes());
		assertEquals(LocalDate.now().plusDays(3).atTime(14, 0), response.lectureEndDateTime());
	}

	@Test
	@DisplayName("강연 수정 시 진행 시간이 60분 또는 120분이 아니면 거절한다.")
	void updateLectureRejectsInvalidDuration() {
		LectureUpdateRequest request = new LectureUpdateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), null, Set.of(), 90, null, null, null, null, null, null);

		var exception = assertThrows(ResponseStatusException.class, () -> lectureService.updateLecture(1L, 1L, Role.USER, request));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("강연이 시작된 뒤에는 진행 시간을 바꿀 수 없다.")
	void updateLectureRejectsDurationChangeAfterStart() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LocalDateTime startedAt = LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul")).minusMinutes(10);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소",
				startedAt.toLocalDate(), startedAt.toLocalTime(), startedAt.minusDays(1), 20, 1L);
		lecture.open();
		LectureUpdateRequest request = new LectureUpdateRequest("title", "description", null, 20, "장소",
				startedAt.toLocalDate(), startedAt.toLocalTime(), startedAt.minusDays(1), null, Set.of(), 120, null, null, null, null, null, null);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));

		var exception = assertThrows(ResponseStatusException.class, () -> lectureService.updateLecture(1L, 1L, Role.USER, request));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		assertEquals("강연이 시작된 뒤에는 진행 시간을 바꿀 수 없습니다.", exception.getReason());
		assertEquals(60, lecture.getDurationMinutes());
	}

	@Test
	@DisplayName("강연을 만들면 학생회 채널로 접수 알림을 발행한다.")
	void createLecturePublishesSubmittedEvent() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.ADMIN, 1L);
		var request = new LectureCreateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusHours(12), null, Set.of(), null, null, null, null, null, null, null, null);

		when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
		when(lectureRepository.save(any(LectureEntity.class))).thenAnswer(invocation -> {
			LectureEntity lecture = invocation.getArgument(0);
			TestEntityFactory.setId(lecture, 1L);
			return lecture;
		});
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);
		lenient().when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

		lectureService.createLecture(1L, request);

		verify(discordEvents).publish(eq(DiscordEventType.LECTURE_SUBMITTED), any(LectureEntity.class));
	}

	@Test
	@DisplayName("승인 대기 강연을 승인할 때만 승인 알림을 발행한다.")
	void updateLectureApprovalPublishesApprovedEventOnlyOnTransition() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), 20, 1L);
		lecture.updateApprovalStatus(ApprovalStatus.PENDING, null);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);

		lectureService.updateLectureApproval(1L, Role.ADMIN, new LectureApprovalRequest(ApprovalStatus.APPROVED, null));
		lectureService.updateLectureApproval(1L, Role.ADMIN, new LectureApprovalRequest(ApprovalStatus.APPROVED, null));

		verify(discordEvents, times(1)).publish(DiscordEventType.LECTURE_APPROVED, lecture);
	}

	@Test
	@DisplayName("강연 생성 시 중점 학년은 정렬하고, 태그는 앞의 #과 공백을 지우고 대소문자 중복을 합친다. C#의 #은 남긴다.")
	void createLectureStoresTargetGradesAndNormalizedTags() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.ADMIN, 1L);
		var request = new LectureCreateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusHours(12), null, Set.of(), null,
				Set.of(3, 2), List.of(" #Spring ", "spring", "백엔드", "  ", "C#"), null, null, null, null, null);

		when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
		when(lectureRepository.save(any(LectureEntity.class))).thenAnswer(invocation -> {
			LectureEntity lecture = invocation.getArgument(0);
			TestEntityFactory.setId(lecture, 1L);
			return lecture;
		});
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);
		lenient().when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.createLecture(1L, request);

		assertEquals(List.of(2, 3), response.targetGrades());
		assertEquals(List.of("Spring", "백엔드", "C#"), response.tags());
	}

	@Test
	@DisplayName("태그가 5개를 넘으면 거절한다.")
	void createLectureRejectsTooManyTags() {
		var request = new LectureCreateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusHours(12), null, Set.of(), null,
				null, List.of("a", "b", "c", "d", "e", "f"), null, null, null, null, null);

		var exception = assertThrows(ResponseStatusException.class, () -> lectureService.createLecture(1L, request));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("20자가 넘는 태그는 거절한다.")
	void createLectureRejectsTooLongTag() {
		var request = new LectureCreateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusHours(12), null, Set.of(), null,
				null, List.of("a".repeat(21)), null, null, null, null, null);

		var exception = assertThrows(ResponseStatusException.class, () -> lectureService.createLecture(1L, request));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("강연 수정 시 중점 학년과 태그를 보내지 않으면 기존 값을 유지한다.")
	void updateLectureKeepsTargetGradesAndTagsWhenNull() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), 20, 1L);
		lecture.updateTargetGrades(Set.of(1));
		lecture.updateTags(List.of("AI"));
		LectureUpdateRequest request = new LectureUpdateRequest("new title", "description", null, 20, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), null, Set.of(), null, null, null, null, null, null, null);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);
		lenient().when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.updateLecture(1L, 1L, Role.USER, request);

		assertEquals(List.of(1), response.targetGrades());
		assertEquals(List.of("AI"), response.tags());
	}

	@Test
	@DisplayName("강연 수정 시 중점 학년과 태그를 보내면 통째로 바꾼다. 빈 목록이면 비운다.")
	void updateLectureReplacesTargetGradesAndTags() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), 20, 1L);
		lecture.updateTargetGrades(Set.of(1));
		lecture.updateTags(List.of("AI"));
		LectureUpdateRequest request = new LectureUpdateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), null, Set.of(), null,
				Set.of(2, 3), List.of(), null, null, null, null);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);
		lenient().when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.updateLecture(1L, 1L, Role.USER, request);

		assertEquals(List.of(2, 3), response.targetGrades());
		assertEquals(List.of(), response.tags());
	}

	@Test
	@DisplayName("학년별 정원이 0인 학년은 중점 학년으로 지정할 수 없다.")
	void createLectureRejectsTargetGradeWithoutCapacity() {
		var request = new LectureCreateRequest("title", "description", Map.of(1, 0, 2, 10, 3, 10), null, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusHours(12), null, Set.of(), null,
				Set.of(1, 2), null, null, null, null, null, null);

		var exception = assertThrows(ResponseStatusException.class, () -> lectureService.createLecture(1L, request));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	@DisplayName("중점 학년을 유지한 채 정원에서 그 학년을 빼면 거절한다.")
	void updateLectureRejectsKeptTargetGradeWhenCapacityRemoved() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), null, 1L);
		lecture.setCapacityByGrade(Map.of(1, 10, 2, 10));
		lecture.updateTargetGrades(Set.of(1));
		LectureUpdateRequest request = new LectureUpdateRequest("title", "description", Map.of(2, 10), null, "장소", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), null, Set.of(), null,
				null, null, null, null, null, null);

		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));

		var exception = assertThrows(ResponseStatusException.class, () -> lectureService.updateLecture(1L, 1L, Role.USER, request));
		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		assertEquals(List.of(1), lecture.getTargetGrades());
	}

	@Test
	@DisplayName("태그 안의 연속 공백은 하나로 합치고, 길이는 실제 글자 수(이모지 1글자)로 센다.")
	void createLectureCollapsesSpacesAndCountsCodePoints() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.ADMIN, 1L);
		String twentyEmojis = "\uD83D\uDE00".repeat(20);
		var request = new LectureCreateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(1), LocalTime.NOON, LocalDateTime.now().plusHours(12), null, Set.of(), null,
				null, List.of("Spring  Boot", "spring boot", twentyEmojis), null, null, null, null, null);

		when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
		when(lectureRepository.save(any(LectureEntity.class))).thenAnswer(invocation -> {
			LectureEntity lecture = invocation.getArgument(0);
			TestEntityFactory.setId(lecture, 1L);
			return lecture;
		});
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);
		lenient().when(lectureEnrollmentRepository.findByLectureIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.createLecture(1L, request);

		assertEquals(List.of("Spring Boot", twentyEmojis), response.tags());
	}

	private void stubSavedLecture() {
		when(lectureRepository.save(any(LectureEntity.class))).thenAnswer(invocation -> {
			LectureEntity lecture = invocation.getArgument(0);
			TestEntityFactory.setId(lecture, 1L);
			return lecture;
		});
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);
		lenient().when(lectureEnrollmentRepository.findByLectureIdAndUserId(eq(1L), any())).thenReturn(Optional.empty());
	}

	/** 정규 릴스 일정을 정해 둔 강연. 승인 마감이 approvalDeadline이고 나머지는 주간 일정 기본값과 같은 간격이다. */
	private static LectureEntity regularLecture(UserEntity creator, LocalDateTime approvalDeadline) {
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "장소", null, null, null, 20, 1L);
		LocalDate lectureDate = approvalDeadline.toLocalDate().plusDays(5);
		lecture.applyWeeklyPlan(approvalDeadline, approvalDeadline, approvalDeadline.plusDays(1),
				approvalDeadline.plusDays(4), lectureDate.atTime(17, 30),
				lectureDate, LocalTime.of(19, 30), 110);
		return lecture;
	}

	@Test
	@DisplayName("연사가 만든 강연은 정규 릴스가 되고, 보낸 날짜와 상관없이 주간 고정 일정으로 정해진다.")
	void createLectureByUserAppliesWeeklySchedule() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		var request = new LectureCreateRequest("title", "description", null, 20, "장소", LocalDate.now().plusDays(30), LocalTime.NOON, LocalDateTime.now().plusDays(29), null, Set.of(), 60, null, null, null, null, null, null, null);
		when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
		stubSavedLecture();
		LocalDateTime before = LocalDateTime.now(ZoneId.of("Asia/Seoul"));

		LectureDetailResponse response = lectureService.createLecture(1L, request);

		assertEquals("REGULAR", response.lectureType());
		assertTrue(response.approvalDeadline().isAfter(before));
		assertEquals(DayOfWeek.THURSDAY, response.approvalDeadline().getDayOfWeek());
		assertEquals(LocalTime.of(16, 20), response.approvalDeadline().toLocalTime());
		assertEquals(response.approvalDeadline(), response.applicationOpenAt());
		assertEquals(response.approvalDeadline().plusDays(1), response.applicationDeadline());
		assertEquals(response.approvalDeadline().plusDays(4), response.additionalOpenAt());
		assertEquals(DayOfWeek.TUESDAY, response.lectureDate().getDayOfWeek());
		assertEquals(response.approvalDeadline().toLocalDate().plusDays(5), response.lectureDate());
		assertEquals(LocalTime.of(19, 30), response.lectureTime());
		assertEquals(110, response.durationMinutes());
		assertEquals(response.lectureDate().atTime(17, 30), response.additionalDeadline());
	}

	@Test
	@DisplayName("학생회가 만든 강연은 특별 강연이라 보낸 일정을 그대로 쓴다.")
	void createLectureByAdminKeepsRequestedSchedule() {
		UserEntity creator = TestEntityFactory.createUser("admin@test.com", "admin", null, Role.ADMIN, 1L);
		LocalDate date = LocalDate.now().plusDays(3);
		LocalDateTime deadline = LocalDateTime.now(ZoneId.of("Asia/Seoul")).plusDays(1);
		var request = new LectureCreateRequest("title", "description", null, 20, "장소", date, LocalTime.NOON, deadline, null, Set.of(), 120, null, null, null, null, null, null, null);
		when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
		stubSavedLecture();

		LectureDetailResponse response = lectureService.createLecture(1L, request);

		assertEquals("SPECIAL", response.lectureType());
		assertEquals(date, response.lectureDate());
		assertEquals(LocalTime.NOON, response.lectureTime());
		assertEquals(deadline, response.applicationDeadline());
		assertEquals(120, response.durationMinutes());
		assertNull(response.approvalDeadline());
	}

	@Test
	@DisplayName("특별 강연은 날짜·시간·신청 마감 중 하나라도 없으면 거절한다.")
	void createLectureByAdminRequiresSchedule() {
		UserEntity creator = TestEntityFactory.createUser("admin@test.com", "admin", null, Role.ADMIN, 1L);
		var request = new LectureCreateRequest("title", "description", null, 20, "장소", null, LocalTime.NOON, LocalDateTime.now().plusDays(1), null, Set.of(), null, null, null, null, null, null, null, null);
		when(userRepository.findById(1L)).thenReturn(Optional.of(creator));

		var exception = assertThrows(ResponseStatusException.class, () -> lectureService.createLecture(1L, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		verify(lectureRepository, never()).save(any());
	}

	@Test
	@DisplayName("개설 가능 요일이 아니면 정규 릴스를 만들 수 없다.")
	void createLectureRejectsOutsideCreationDays() {
		DayOfWeek today = LocalDate.now(ZoneId.of("Asia/Seoul")).getDayOfWeek();
		String otherDays = Arrays.stream(DayOfWeek.values()).filter(day -> day != today).map(Enum::name).collect(Collectors.joining(","));
		LectureService service = newService(scheduleWithCreationDays(otherDays));
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		var request = new LectureCreateRequest("title", "description", null, 20, "장소", null, null, null, null, Set.of(), null, null, null, null, null, null, null, null);
		when(userRepository.findById(1L)).thenReturn(Optional.of(creator));

		var exception = assertThrows(ResponseStatusException.class, () -> service.createLecture(1L, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		verify(lectureRepository, never()).save(any());
	}

	@Test
	@DisplayName("정규 릴스를 수정해도 날짜·신청 시각·진행 시간은 바뀌지 않는다.")
	void updateRegularLectureKeepsSchedule() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = regularLecture(creator, LocalDateTime.of(2030, 1, 3, 16, 20));
		LocalDate lectureDate = lecture.getLectureDate();
		LocalDateTime deadline = lecture.getApplicationDeadline();
		var request = new LectureUpdateRequest("new title", "description", null, 20, "새 장소", LocalDate.of(2030, 2, 1), LocalTime.NOON, LocalDateTime.of(2030, 1, 31, 12, 0), LocalDateTime.of(2030, 1, 30, 12, 0), Set.of(), 60, null, null, null, null, null, null);
		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));
		lenient().when(lectureEnrollmentRepository.countByLectureIdAndStatus(eq(1L), any())).thenReturn(0L);
		lenient().when(lectureEnrollmentRepository.findByLectureIdAndUserId(eq(1L), any())).thenReturn(Optional.empty());

		LectureDetailResponse response = lectureService.updateLecture(1L, 1L, Role.USER, request);

		assertEquals("new title", response.title());
		assertEquals("새 장소", response.lectureLocation());
		assertEquals(lectureDate, response.lectureDate());
		assertEquals(LocalTime.of(19, 30), response.lectureTime());
		assertEquals(deadline, response.applicationDeadline());
		assertEquals(110, response.durationMinutes());
	}

	@Test
	@DisplayName("정규 릴스는 승인 마감이 지나면 승인할 수 없다.")
	void updateLectureApprovalRejectsAfterApprovalDeadline() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = regularLecture(creator, LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusMinutes(1));
		lecture.updateApprovalStatus(ApprovalStatus.PENDING, null);
		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));

		var exception = assertThrows(ResponseStatusException.class,
				() -> lectureService.updateLectureApproval(1L, Role.ADMIN, new LectureApprovalRequest(ApprovalStatus.APPROVED, null)));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		assertEquals(ApprovalStatus.PENDING, lecture.getApprovalStatus());
	}

	@Test
	@DisplayName("사설 강연은 누구나 열 수 있고, 승인 없이 바로 공개되며 공개 채널에 개설 알림을 보낸다.")
	void createPrivateLectureIsApprovedImmediately() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LocalDate date = LocalDate.now().plusDays(3);
		LocalDateTime deadline = LocalDateTime.now(ZoneId.of("Asia/Seoul")).plusDays(1);
		var request = new LectureCreateRequest("title", "description", null, 20, "홈베이스", date, LocalTime.of(18, 0), deadline, null, Set.of(), 60, null, null, null, null, null, null, true);
		when(userRepository.findById(1L)).thenReturn(Optional.of(creator));
		stubSavedLecture();

		LectureDetailResponse response = lectureService.createLecture(1L, request);

		assertEquals("PRIVATE", response.lectureType());
		assertEquals("APPROVED", response.approvalStatus());
		assertEquals(date, response.lectureDate());
		verify(discordEvents).publish(eq(DiscordEventType.PRIVATE_LECTURE_OPENED), any(LectureEntity.class));
		verify(discordEvents, never()).publish(eq(DiscordEventType.LECTURE_SUBMITTED), any(LectureEntity.class));
	}

	@Test
	@DisplayName("사설 강연은 학생회 승인을 바꿀 수 없다.")
	void updateLectureApprovalRejectsPrivateLecture() {
		UserEntity creator = TestEntityFactory.createUser("creator@test.com", "creator", "1000000000", Role.USER, 1L);
		LectureEntity lecture = TestEntityFactory.createLecture("title", "description", creator, "홈베이스", LocalDate.now().plusDays(3), LocalTime.NOON, LocalDateTime.now().plusDays(2), 20, 1L);
		lecture.markPrivate();
		when(lectureRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(lecture));

		var exception = assertThrows(ResponseStatusException.class,
				() -> lectureService.updateLectureApproval(1L, Role.ADMIN, new LectureApprovalRequest(ApprovalStatus.PENDING, "x")));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		assertEquals(ApprovalStatus.APPROVED, lecture.getApprovalStatus());
	}

	@Test
	@DisplayName("승인 마감(EXPIRED) 상태는 학생회가 직접 지정할 수 없다.")
	void updateLectureApprovalRejectsExpiredRequest() {
		var exception = assertThrows(ResponseStatusException.class,
				() -> lectureService.updateLectureApproval(1L, Role.ADMIN, new LectureApprovalRequest(ApprovalStatus.EXPIRED, null)));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		verify(lectureRepository, never()).findByIdForUpdate(any());
	}
}
