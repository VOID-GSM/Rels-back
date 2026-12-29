	package com.example.rels.domain.lecture.service;
	
	import java.time.LocalDate;
	import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collection;
	import java.util.HashMap;
import java.util.LinkedHashMap;
	import java.util.List;
import java.util.Locale;
	import java.util.Map;
	import java.util.Objects;
	import java.util.Set;
	import java.util.stream.Collectors;
	
	import com.example.rels.domain.lecture.dto.request.*;
	import com.example.rels.domain.lecture.dto.response.*;
	import org.springframework.data.domain.Page;
	import org.springframework.data.domain.Pageable;
	import org.springframework.http.HttpStatus;
	import org.springframework.stereotype.Service;
	import org.springframework.transaction.annotation.Transactional;
	import org.springframework.web.server.ResponseStatusException;
	
	import com.example.rels.domain.user.entity.Role;
	import com.example.rels.domain.user.entity.UserEntity;
	import com.example.rels.domain.user.repository.UserRepository;
	import com.example.rels.domain.lecture.entity.ApprovalStatus;
	import com.example.rels.domain.lecture.entity.EnrollmentStatus;
	import com.example.rels.domain.lecture.entity.LectureEnrollmentEntity;
	import com.example.rels.domain.lecture.entity.LectureEntity;
	import com.example.rels.domain.lecture.entity.LectureStatus;
	import com.example.rels.domain.lecture.repository.LectureEnrollmentCountProjection;
	import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
	import com.example.rels.domain.lecture.repository.LectureMaterialRepository;
	import com.example.rels.domain.lecture.repository.LectureLiveApplicationRepository;
	import com.example.rels.domain.lecture.entity.LectureLiveApplicationEntity;
	import com.example.rels.domain.lecture.entity.LiveMode;
	import com.example.rels.domain.lecture.repository.LectureRepository;
	import com.example.rels.global.discord.DiscordEventType;
	
	@Service
	public class LectureService {
	
		private static final int MIN_CAPACITY = 10;
		private static final int MAX_TAG_COUNT = 5;
		private static final int MAX_TAG_LENGTH = 20;
	
		private final LectureRepository lectureRepository;
		private final LectureEnrollmentRepository lectureEnrollmentRepository;
		private final UserRepository userRepository;
		private final LectureTimeValidator timeValidator;
		private final LectureLifecycleHandler lifecycleHandler;
		private final LectureAccessValidator accessValidator;
		private final LectureDiscordEvents discordEvents;
		private final LectureMaterialRepository lectureMaterialRepository;
		private final LectureMaterialStorage materialStorage;
		private final LectureSurveyService surveyService;
		private final LectureLiveService lectureLiveService;
		private final LectureLiveApplicationRepository liveApplicationRepository;
		private final WeeklySchedule weeklySchedule;
		private final LectureApplicationPolicy applicationPolicy;
		private final LectureWebNotifications webNotifications;
	
		public LectureService(LectureRepository lectureRepository,
							  LectureEnrollmentRepository lectureEnrollmentRepository,
							  UserRepository userRepository,
							  LectureTimeValidator timeValidator,
							  LectureLifecycleHandler lifecycleHandler,
							  LectureAccessValidator accessValidator,
							  LectureDiscordEvents discordEvents,
						  LectureMaterialRepository lectureMaterialRepository,
						  LectureMaterialStorage materialStorage,
						  LectureSurveyService surveyService,
						  LectureLiveService lectureLiveService,
						  LectureLiveApplicationRepository liveApplicationRepository,
						  WeeklySchedule weeklySchedule,
						  LectureApplicationPolicy applicationPolicy,
						  LectureWebNotifications webNotifications) {
			this.lectureRepository = lectureRepository;
			this.lectureEnrollmentRepository = lectureEnrollmentRepository;
			this.userRepository = userRepository;
			this.timeValidator = timeValidator;
			this.lifecycleHandler = lifecycleHandler;
			this.accessValidator = accessValidator;
			this.discordEvents = discordEvents;
			this.lectureMaterialRepository = lectureMaterialRepository;
			this.materialStorage = materialStorage;
			this.surveyService = surveyService;
			this.lectureLiveService = lectureLiveService;
			this.liveApplicationRepository = liveApplicationRepository;
			this.weeklySchedule = weeklySchedule;
			this.applicationPolicy = applicationPolicy;
			this.webNotifications = webNotifications;
		}
	
		@Transactional
		public LectureDetailResponse createLecture(Long userId, LectureCreateRequest request) {
			// 라이브 전용 강연은 좌석이 없어 정원을 받지 않는다(보내도 버린다).
			boolean liveOnly = Boolean.TRUE.equals(request.liveOnly());
			Map<Integer, Integer> capacityByGrade = liveOnly ? null : request.capacityByGrade();
			Integer totalCapacity = liveOnly ? null : request.totalCapacity();
			validateLectureCapacityRules(capacityByGrade, totalCapacity);
			validateLocation(request.lectureLocation(), liveOnly);
			validateDurationMinutes(request.durationMinutes());
			List<String> tags = normalizeTags(request.tags());
			validateTargetGradesWithCapacity(request.targetGrades(), capacityByGrade);

			UserEntity creator = requireUser(userId);
			LocalDateTime now = SchoolTime.now();
			// 사설 강연(privateLecture)은 누구나 연다. 아니면 학생회가 열면 특별 강연, 그 밖의 사람이 열면 정규 릴스다.
			// 특별·사설 강연은 일정을 직접 정하고, 정규 릴스는 주간 고정 일정을 따른다.
			boolean privateLecture = Boolean.TRUE.equals(request.privateLecture());
			boolean special = !privateLecture && creator.getRole() == Role.ADMIN;
			boolean customSchedule = special || privateLecture;
			if (customSchedule) {
				// 일정 값은 특별·사설 강연에서만 쓰므로 여기서만 검사한다. 정규 릴스는 보내도 무시한다.
				validateSpecialSchedule(request.lectureDate(), request.lectureTime(), request.applicationDeadline());
				timeValidator.validateApplicationDeadline(request.lectureDate(), request.lectureTime(), request.applicationDeadline());
				timeValidator.validateApplicationOpenAt(request.applicationOpenAt(), request.applicationDeadline());
				if (!request.applicationDeadline().isAfter(now)) {
					throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "신청 마감 시각은 현재보다 미래여야 합니다.");
				}
				timeValidator.validateNewApplicationOpenAt(request.applicationOpenAt(), now);
			} else if (!weeklySchedule.isCreationDay(now)) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
						"릴스 개설은 " + weeklySchedule.creationDaysText() + "요일에만 할 수 있습니다.");
			}
	
			LectureEntity lecture = new LectureEntity(
					request.title(),
					request.description(),
					creator,
					request.lectureLocation(),
					request.lectureDate(),
					request.lectureTime(),
					request.applicationDeadline(),
					totalCapacity
			);
			lecture.setCapacityByGrade(capacityByGrade);
			lecture.updateLiveOnly(liveOnly);
			if (customSchedule) {
				if (privateLecture) {
					lecture.markPrivate();
				} else {
					lecture.markSpecial();
				}
				// 사설 강연은 승인 절차가 없어서, 신청 시작 시각을 비우면 개설하자마자 신청을 받는다.
				lecture.updateApplicationOpenAt(request.applicationOpenAt() == null && privateLecture
						? now
						: request.applicationOpenAt());
				lecture.updateDurationMinutes(request.durationMinutes() == null
						? LectureEntity.DEFAULT_DURATION_MINUTES
						: request.durationMinutes());
			} else {
				WeeklySchedule.WeeklyPlan plan = weeklySchedule.planFor(now);
				lecture.applyWeeklyPlan(plan.approvalDeadline(), plan.firstOpenAt(), plan.firstDeadline(),
						plan.additionalOpenAt(), plan.additionalDeadline(),
						plan.lectureDate(), plan.lectureTime(), plan.durationMinutes());
			}
			lecture.updateTargetGrades(request.targetGrades());
			lecture.updateTags(tags);
			lecture.updatePreQuestionEnabled(Boolean.TRUE.equals(request.preQuestionEnabled()));
			lecture.updateLiveModeSetting(request.liveMode() == null ? LiveMode.BOTH : request.liveMode());
			lecture.updateSpeakers(resolveSpeakers(request.speakerIds()));
			lecture = lectureRepository.save(lecture);
			surveyService.syncQuestions(lecture, request.surveyQuestions());
			lifecycleHandler.refreshLectureLifecycle(lecture, now);
			// 사설 강연은 승인 없이 바로 열려서 학생회 접수 알림 대신 공개 채널에 개설을 알린다.
			discordEvents.publish(privateLecture ? DiscordEventType.PRIVATE_LECTURE_OPENED : DiscordEventType.LECTURE_SUBMITTED, lecture);
			if (!privateLecture) {
				webNotifications.lectureSubmitted(lecture);
			}
			return toLectureDetail(lecture, userId);
		}
	
		@Transactional(readOnly = true)
		public Page<LectureSummaryResponse> getLectures(Pageable pageable, Long viewerId) {
			Page<LectureEntity> lectures = viewerId == null
					? lectureRepository.findAllByApprovalStatusOrderByCreatedAtDesc(ApprovalStatus.APPROVED, pageable)
					: lectureRepository.findVisibleToUser(ApprovalStatus.APPROVED, viewerId, pageable);
			Map<Long, Map<EnrollmentStatus, Long>> enrollmentCountsByLectureId = getEnrollmentCountsByLectureIds(lectures.getContent());
			Map<Long, String> myEnrollmentStatusByLectureId = getMyEnrollmentStatusByLectureIds(lectures.getContent(), viewerId);
	
			return lectures.map(lecture -> toLectureSummary(lecture, enrollmentCountsByLectureId, myEnrollmentStatusByLectureId, viewerId));
		}
	
		@Transactional(readOnly = true)
		public Page<LectureSummaryResponse> getPendingLectures(Role currentUserRole, Pageable pageable) {
			accessValidator.validateAdmin(currentUserRole);
			Page<LectureEntity> lectures = lectureRepository.findAllByApprovalStatusOrderByCreatedAtDesc(ApprovalStatus.PENDING, pageable);
			Map<Long, Map<EnrollmentStatus, Long>> enrollmentCountsByLectureId = getEnrollmentCountsByLectureIds(lectures.getContent());
	
			return lectures.map(lecture -> toLectureSummary(lecture, enrollmentCountsByLectureId, Map.of(), null));
		}
	
		@Transactional
		public void updateLectureApproval(Long lectureId, Role currentUserRole, LectureApprovalRequest request) {
			accessValidator.validateAdmin(currentUserRole);
			if (request.approvalStatus() == ApprovalStatus.EXPIRED) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "승인 마감 처리는 직접 할 수 없습니다.");
			}
			LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);
			if (lecture.isPrivate()) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "사설 강연은 학생회 승인 없이 열립니다.");
			}
			validateWithinApprovalDeadline(lecture);
			boolean wasApproved = lecture.getApprovalStatus() == ApprovalStatus.APPROVED;
			lecture.updateApprovalStatus(request.approvalStatus(), request.rejectionReason());
	
			if (request.approvalStatus() == ApprovalStatus.APPROVED) {
				long enrolledCount = lectureEnrollmentRepository.countByLectureIdAndStatus(lectureId, EnrollmentStatus.ENROLLED);
				lifecycleHandler.refreshLectureLifecycle(lecture, SchoolTime.now(), enrolledCount);
				if (!wasApproved) {
					discordEvents.publish(DiscordEventType.LECTURE_APPROVED, lecture);
					webNotifications.lectureApproved(lecture);
				}
			}
		}
	
		@Transactional(readOnly = true)
		public LectureDetailResponse getLectureDetail(Long lectureId, Long userId, Role userRole) {
			LectureEntity lecture = accessValidator.requireLecture(lectureId);
			accessValidator.validateApprovalVisibility(lecture, userId, userRole);
			return toLectureDetail(lecture, userId);
		}
	
		@Transactional(readOnly = true)
		public LectureDetailResponse getLectureDetailForDiscord(Long lectureId) {
			LectureEntity lecture = accessValidator.requireLecture(lectureId);
			accessValidator.validateApprovalVisibility(lecture, null, null);
			return toLectureDetail(lecture, null);
		}
	
		@Transactional
		public LectureDetailResponse updateLecture(Long lectureId, Long userId, Role userRole, LectureUpdateRequest request) {
			validateLectureCapacityRules(request.capacityByGrade(), request.totalCapacity());
			validateDurationMinutes(request.durationMinutes());
			List<String> tags = request.tags() == null ? null : normalizeTags(request.tags());
	
			LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);
			accessValidator.validateCreator(lecture, userId, userRole);
			boolean liveOnly = request.liveOnly() != null ? request.liveOnly() : lecture.isLiveOnly();
			if (liveOnly && !lecture.isLiveOnly() && lectureEnrollmentRepository.existsByLectureId(lectureId)) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "좌석 신청자가 있어 라이브 전용으로 바꿀 수 없습니다.");
			}
			validateLocation(request.lectureLocation(), liveOnly);
			Map<Integer, Integer> capacityByGrade = liveOnly ? null : request.capacityByGrade();
			Integer totalCapacity = liveOnly ? null : request.totalCapacity();
			// 정규 릴스는 일정이 주간 고정이라 날짜·신청 시각·진행 시간은 보내도 그대로 둔다.
			boolean regular = lecture.isRegular();
			// 사설 강연은 신청 시작 시각을 비워 보내면 기존 값을 유지한다(비우면 승인일 16:20 규칙이 적용되는 특별 강연과 다르다).
			LocalDateTime requestedOpenAt = request.applicationOpenAt() == null && lecture.isPrivate()
					? lecture.getApplicationOpenAt()
					: request.applicationOpenAt();
			if (!regular) {
				validateSpecialSchedule(request.lectureDate(), request.lectureTime(), request.applicationDeadline());
				timeValidator.validateApplicationDeadline(request.lectureDate(), request.lectureTime(), request.applicationDeadline());
				timeValidator.validateApplicationOpenAt(requestedOpenAt, request.applicationDeadline());
				validateApplicationOpenAtChange(lecture, requestedOpenAt);
				validateDurationChange(lecture, request.durationMinutes());
			}
			// 중점 학년을 보내지 않으면(유지) 기존 중점 학년과 새 정원을 맞춰 본다.
			validateTargetGradesWithCapacity(
					request.targetGrades() != null ? request.targetGrades() : lecture.getTargetGrades(),
					capacityByGrade);

			lecture.updateAllDetails(
					request.title(),
					request.description(),
					capacityByGrade,
					totalCapacity,
					request.lectureLocation(),
					regular ? lecture.getLectureDate() : request.lectureDate(),
					regular ? lecture.getLectureTime() : request.lectureTime(),
					regular ? lecture.getApplicationDeadline() : request.applicationDeadline()
			);
			if (!regular) {
				lecture.updateApplicationOpenAt(requestedOpenAt);
				if (request.durationMinutes() != null) {
					lecture.updateDurationMinutes(request.durationMinutes());
				}
			}
			lecture.updateLiveOnly(liveOnly);
			// 진행 시간과 같이, 보내지 않으면(null) 기존 값을 유지한다.
			if (request.targetGrades() != null) {
				lecture.updateTargetGrades(request.targetGrades());
			}
			if (tags != null) {
				lecture.updateTags(tags);
			}
			if (request.preQuestionEnabled() != null) {
				lecture.updatePreQuestionEnabled(request.preQuestionEnabled());
			}
			if (request.liveMode() != null) {
				lecture.updateLiveModeSetting(request.liveMode());
			}
			surveyService.syncQuestions(lecture, request.surveyQuestions());
			lecture.updateSpeakers(resolveSpeakers(request.speakerIds()));
			lifecycleHandler.refreshLectureLifecycle(lecture, SchoolTime.now());
	
			return toLectureDetail(lecture, userId);
		}
	
		/** 장소는 라이브 전용 강연이 아니면 필수다. */
		private void validateLocation(String lectureLocation, boolean liveOnly) {
			if (!liveOnly && (lectureLocation == null || lectureLocation.isBlank())) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "장소를 입력해 주세요. 라이브로만 하는 강연이면 라이브 전용으로 설정해 주세요.");
			}
		}

		/** 특별 강연은 날짜·시간·신청 마감을 직접 정해야 한다. */
		private void validateSpecialSchedule(LocalDate lectureDate, LocalTime lectureTime, LocalDateTime applicationDeadline) {
			if (lectureDate == null || lectureTime == null || applicationDeadline == null) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "특별 강연은 강연 날짜, 시작 시각, 신청 마감 시각을 입력해야 합니다.");
			}
		}

		/**
		 * 정규 릴스는 승인 마감(목 16:20) 전까지만 승인·거절할 수 있다. 마감이 지나면 그 주 개설이 끝난다.
		 * 특별 강연은 기한이 없다.
		 */
		private void validateWithinApprovalDeadline(LectureEntity lecture) {
			if (!lecture.isRegular()) {
				return;
			}
			if (lecture.getApprovalStatus() == ApprovalStatus.EXPIRED
					|| (lecture.getApprovalDeadline() != null && !SchoolTime.now().isBefore(lecture.getApprovalDeadline()))) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "승인 마감 시각이 지나 이번 주 개설이 마감됐습니다.");
			}
		}

		/**
		 * 진행 시간을 바꿀 때만 본다. 그대로 다시 보낸 값은 통과시킨다.
		 * 강연이 시작된 뒤에 바꾸면 이미 CLOSE된 상태와 새 종료 시각이 어긋나거나, 진행 중인 강연이 바로 CLOSE되므로 막는다.
		 */
		private void validateDurationChange(LectureEntity lecture, Integer requestedDuration) {
			if (requestedDuration == null || requestedDuration == lecture.getDurationMinutes()) {
				return;
			}
			LocalDateTime lectureStart = lecture.getLectureStartDateTime();
			if (lectureStart != null && !SchoolTime.now().isBefore(lectureStart)) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "강연이 시작된 뒤에는 진행 시간을 바꿀 수 없습니다.");
			}
		}

		/**
		 * 신청 시작 시각을 바꿀 때만 본다. 그대로 다시 보낸 값은 이미 지난 시각이어도 통과시킨다.
		 * 이미 신청한 학생이 있으면 바꿀 수 없다. 먼저 신청한 학생과 새 기준이 어긋나기 때문이다.
		 */
		private void validateApplicationOpenAtChange(LectureEntity lecture, LocalDateTime requestedOpenAt) {
			if (Objects.equals(lecture.getApplicationOpenAt(), requestedOpenAt)) {
				return;
			}
			if (lectureEnrollmentRepository.existsByLectureId(lecture.getId())) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "이미 신청한 학생이 있어 신청 시작 시각을 바꿀 수 없습니다.");
			}
			timeValidator.validateNewApplicationOpenAt(requestedOpenAt, SchoolTime.now());
		}

		@Transactional
		public void deleteLecture(Long lectureId, Long userId, Role userRole) {
			LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);
			accessValidator.validateCreator(lecture, userId, userRole);
	
			lectureEnrollmentRepository.deleteByLectureId(lectureId);
			// 사전질문·자료 행은 DB의 ON DELETE CASCADE로 지워진다. 자료 파일은 커밋 뒤에 지운다.
			lectureLiveService.closeRoomIfLive(lecture);
			lectureRepository.delete(lecture);
			materialStorage.deleteAllAfterCommit(lectureId);
		}
	
		/**
		 * 태그를 정리한다. 앞뒤 공백과 맨 앞의 '#'을 지우고, 안쪽의 연속 공백은 하나로 합치고,
		 * 빈 태그는 버리고, 대소문자만 다른 중복은 처음 것만 남긴다.
		 * 중간이나 끝의 '#'은 남긴다(C#, F# 같은 태그가 C, F로 바뀌지 않게).
		 * 길이는 실제 글자 수(코드 포인트)로 센다. 이모지도 1글자다.
		 * 정리한 뒤 기준으로 최대 5개, 각 20자까지 허용한다.
		 */
		private List<String> normalizeTags(List<String> tags) {
			if (tags == null) {
				return List.of();
			}
			Map<String, String> uniqueTags = new LinkedHashMap<>();
			for (String tag : tags) {
				if (tag == null) {
					continue;
				}
				String cleaned = tag.trim().replaceFirst("^#+", "").trim().replaceAll("\\s+", " ");
				if (cleaned.isEmpty()) {
					continue;
				}
				if (cleaned.codePointCount(0, cleaned.length()) > MAX_TAG_LENGTH) {
					throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "태그는 " + MAX_TAG_LENGTH + "자 이하로 입력해 주세요.");
				}
				uniqueTags.putIfAbsent(cleaned.toLowerCase(Locale.ROOT), cleaned);
			}
			if (uniqueTags.size() > MAX_TAG_COUNT) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "태그는 최대 " + MAX_TAG_COUNT + "개까지 입력할 수 있습니다.");
			}
			return List.copyOf(uniqueTags.values());
		}
	
		/**
		 * 학년별 정원을 쓰는 강연에서 정원이 없거나 0인 학년은 신청할 수 없으므로 중점 학년으로 지정하지 못하게 한다.
		 * 디스코드에서 그 학년이 태그되는데 실제로는 신청이 막히는 일을 막기 위해서다.
		 * 전체 정원만 쓰는 강연은 모든 학년이 신청할 수 있어 보지 않는다.
		 */
		private void validateTargetGradesWithCapacity(Collection<Integer> targetGrades, Map<Integer, Integer> capacityByGrade) {
			if (targetGrades == null || targetGrades.isEmpty() || capacityByGrade == null || capacityByGrade.isEmpty()) {
				return;
			}
			for (Integer grade : targetGrades) {
				Integer capacity = capacityByGrade.get(grade);
				if (capacity == null || capacity <= 0) {
					throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "신청할 수 없는 학년은 중점 학년으로 지정할 수 없습니다. (학년: " + grade + ")");
				}
			}
		}
	
		private void validateDurationMinutes(Integer durationMinutes) {
			if (durationMinutes != null && durationMinutes != 60 && durationMinutes != 120) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "강연 진행 시간은 60분 또는 120분만 선택할 수 있습니다.");
			}
		}
	
		private void validateLectureCapacityRules(Map<Integer, Integer> capacityByGrade, Integer totalCapacity) {
			if (capacityByGrade != null && !capacityByGrade.isEmpty() && totalCapacity != null) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "학년별 정원과 전체 정원은 동시에 설정할 수 없습니다.");
			}
	
			if (totalCapacity != null && totalCapacity < MIN_CAPACITY) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "전체 정원은 " + MIN_CAPACITY + "명 이상이어야 합니다.");
			}
	
			if (capacityByGrade != null && !capacityByGrade.isEmpty()) {
				int gradeCapacitySum = capacityByGrade.values().stream().mapToInt(Integer::intValue).sum();
				if (gradeCapacitySum < MIN_CAPACITY) {
					throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "학년별 정원의 합계는 " + MIN_CAPACITY + "명 이상이어야 합니다.");
				}
				for (Map.Entry<Integer, Integer> e : capacityByGrade.entrySet()) {
					if (e.getValue() == null) {
						throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "학년별 정원 값은 널일 수 없습니다 (학년: " + e.getKey() + ").");
					}
					if (e.getValue() < 0) {
						throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "학년별 정원은 0 이상이어야 합니다. (학년: " + e.getKey() + ")");
					}
				}
			}
		}
	
		private LectureSummaryResponse toLectureSummary(LectureEntity lecture,
														Map<Long, Map<EnrollmentStatus, Long>> enrollmentCountsByLectureId,
														Map<Long, String> myEnrollmentStatusByLectureId,
														Long viewerId) {
			if (lecture.getCreator() == null) {
				throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "강의 생성자 정보가 없습니다.");
			}
			long enrolledCount = getEnrollmentCount(enrollmentCountsByLectureId, lecture.getId(), EnrollmentStatus.ENROLLED);
			LectureStatus lectureStatus = lifecycleHandler.resolveStatus(lecture, SchoolTime.now(), enrolledCount);
			long waitingCount = getEnrollmentCount(enrollmentCountsByLectureId, lecture.getId(), EnrollmentStatus.WAITING);
	
			return new LectureSummaryResponse(
					lecture.getId(),
					lecture.getTitle(),
					lecture.getDescription(),
					lecture.getCreator().getId(),
					lecture.getCreator().getName(),
					lecture.getCreator().getStudentNumber(),
					toSpeakerResponses(lecture),
					lectureStatus.name(),
					lecture.getApprovalStatus().name(),
					lecture.getRejectionReason(),
					enrolledCount,
					waitingCount,
					myEnrollmentStatusByLectureId.get(lecture.getId()),
					lecture.getLectureLocation(),
					lecture.getLectureDate(),
					lecture.getLectureTime(),
					lecture.getApplicationDeadline(),
					lecture.getApplicationOpenAt(),
					lecture.getCreatedAt(),
					lecture.getApprovedAt(),
					new HashMap<>(lecture.getCapacityByGrade()),
					lecture.getTotalCapacity(),
					lecture.getDurationMinutes(),
					lecture.getLectureEndDateTime(),
					lecture.getTargetGrades(),
					lecture.getTags(),
					lecture.getLiveModeSetting().name(),
					lecture.getLectureType().name(),
					lecture.getApprovalDeadline(),
					lecture.getAdditionalOpenAt(),
					lecture.getAdditionalDeadline(),
					applicationPolicy.resolvePhase(lecture, SchoolTime.now()).name(),
					lecture.isConfirmed() || lectureStatus == LectureStatus.CONFIRMED,
					lecture.isLiveOnly()
			);
		}
	
		private Map<Long, String> getMyEnrollmentStatusByLectureIds(List<LectureEntity> lectures, Long viewerId) {
			if (viewerId == null || lectures.isEmpty()) return Map.of();
	
			List<Long> lectureIds = lectures.stream().map(LectureEntity::getId).toList();
	
			return lectureEnrollmentRepository.findAllByUserIdAndLectureIdIn(viewerId, lectureIds).stream()
					.collect(Collectors.toMap(
							enrollment -> enrollment.getLecture().getId(),
							enrollment -> enrollment.getStatus().name()));
		}
	
		private Map<Long, Map<EnrollmentStatus, Long>> getEnrollmentCountsByLectureIds(List<LectureEntity> lectures) {
			if (lectures.isEmpty()) return Map.of();
	
			List<Long> lectureIds = lectures.stream().map(LectureEntity::getId).toList();
	
			return lectureEnrollmentRepository.countEnrollmentsByLectureIds(lectureIds).stream()
					.collect(Collectors.groupingBy(
							LectureEnrollmentCountProjection::getLectureId,
							Collectors.toMap(
									LectureEnrollmentCountProjection::getStatus,
									LectureEnrollmentCountProjection::getEnrollmentCount)));
		}
	
		private long getEnrollmentCount(Map<Long, Map<EnrollmentStatus, Long>> enrollmentCountsByLectureId,
										Long lectureId, EnrollmentStatus status) {
			return enrollmentCountsByLectureId.getOrDefault(lectureId, Map.of())
					.getOrDefault(status, 0L);
		}
	
		private LectureDetailResponse toLectureDetail(LectureEntity lecture, Long userId) {
			if (lecture.getCreator() == null) {
				throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "강의 생성자 정보가 없습니다.");
			}
			long enrolledCount = lectureEnrollmentRepository.countByLectureIdAndStatus(lecture.getId(), EnrollmentStatus.ENROLLED);
			LectureStatus lectureStatus = lifecycleHandler.resolveStatus(lecture, SchoolTime.now(), enrolledCount);
			long waitingCount = lectureEnrollmentRepository.countByLectureIdAndStatus(lecture.getId(), EnrollmentStatus.WAITING);
	
			String myEnrollmentStatus = lectureEnrollmentRepository.findByLectureIdAndUserId(lecture.getId(), userId)
					.map(enrollment -> enrollment.getStatus().name())
					.orElse(null);
	
			return new LectureDetailResponse(
					lecture.getId(),
					lecture.getTitle(),
					lecture.getDescription(),
					lecture.getCreator().getId(),
					lecture.getCreator().getName(),
					lecture.getCreator().getStudentNumber(),
					toSpeakerResponses(lecture),
					lectureStatus.name(),
					lecture.getApprovalStatus().name(),
					lecture.getRejectionReason(),
					enrolledCount,
					waitingCount,
					myEnrollmentStatus,
					lecture.getLectureLocation(),
					lecture.getLectureDate(),
					lecture.getLectureTime(),
					lecture.getApplicationDeadline(),
					lecture.getApplicationOpenAt(),
					lecture.getCreatedAt(),
					lecture.getApprovedAt(),
					new HashMap<>(lecture.getCapacityByGrade()),
					lecture.getTotalCapacity(),
					lecture.getDurationMinutes(),
					lecture.getLectureEndDateTime(),
					lecture.getTargetGrades(),
					lecture.getTags(),
					lecture.isPreQuestionEnabled(),
					lectureMaterialRepository.findAllByLectureIdOrderByCreatedAtAscIdAsc(lecture.getId()).stream()
							.map(LectureMaterialResponse::from)
							.toList(),
					surveyService.getQuestions(lecture.getId()),
					lecture.getLiveModeSetting().name(),
					// 좌석 확정자는 라이브 신청 없이 볼 수 있어 함께 센다. 확정되면 라이브 신청은 지워져 겹치지 않는다.
					enrolledCount + liveApplicationRepository.countApprovedByLectureId(lecture.getId()),
					EnrollmentStatus.ENROLLED.name().equals(myEnrollmentStatus)
							|| (userId != null && liveApplicationRepository.existsApprovedByLectureIdAndUserId(lecture.getId(), userId)),
					lecture.getLectureType().name(),
					lecture.getApprovalDeadline(),
					lecture.getAdditionalOpenAt(),
					lecture.getAdditionalDeadline(),
					applicationPolicy.resolvePhase(lecture, SchoolTime.now()).name(),
					lecture.isConfirmed() || lectureStatus == LectureStatus.CONFIRMED,
					lecture.isLiveOnly(),
					userId != null && liveApplicationRepository.findByLectureIdAndUserId(lecture.getId(), userId)
							.map(application -> !application.isApproved())
							.orElse(false)
			);
		}
	
		private UserEntity requireUser(Long userId) {
			return userRepository.findById(userId)
					.orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));
		}
	
		private Set<UserEntity> resolveSpeakers(Set<Long> speakerIds) {
			if (speakerIds == null || speakerIds.isEmpty()) {
				return Set.of();
			}
			List<UserEntity> speakers = userRepository.findAllById(speakerIds);
			if (speakers.size() != speakerIds.size()) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "등록되지 않은 연사자가 포함되어 있습니다.");
			}
			return Set.copyOf(speakers);
		}
	
		private List<LectureSpeakerResponse> toSpeakerResponses(LectureEntity lecture) {
			return lecture.getSpeakers().stream()
					.map(speaker -> new LectureSpeakerResponse(speaker.getId(), speaker.getName(), speaker.getStudentNumber(),
							speaker.getUserType().name()))
					.toList();
		}
	
		@Transactional(readOnly = true)
		public MyLecturesResponse getMyLectures(Long userId) {
			requireUser(userId);
	
			List<LectureEnrollmentEntity> myEnrollments = lectureEnrollmentRepository.findAllByUserId(userId);
			List<MyEnrolledLectureResponse> enrolledLectures = myEnrollments.stream()
					.map(enrollment -> {
						if (enrollment.getLecture().getCreator() == null) {
							throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "강의 생성자 정보가 없습니다.");
						}
						return new MyEnrolledLectureResponse(
								enrollment.getLecture().getId(),
								enrollment.getLecture().getTitle(),
								enrollment.getLecture().getStatus().name(),
								enrollment.getStatus().name(),
								enrollment.getLecture().getCreator().getName(),
								enrollment.getLecture().getCreator().getStudentNumber(),
								enrollment.getLecture().getLectureLocation(),
								enrollment.getLecture().getLectureDate(),
								enrollment.getLecture().getLectureTime(),
								enrollment.getLecture().getApplicationDeadline(),
								enrollment.getRequestedAt(),
								enrollment.getLecture().getDurationMinutes(),
								enrollment.getLecture().getLectureEndDateTime(),
								enrollment.getLecture().getTargetGrades(),
								enrollment.getLecture().getTags()
						);
					})
					.toList();
	
			List<LectureEntity> myLectures = lectureRepository.findAllBySpeakerIdOrderByCreatedAtDesc(userId);
			List<MyCreatedLectureResponse> createdLectures = myLectures.stream()
					.map(lecture -> new MyCreatedLectureResponse(
							lecture.getId(),
							lecture.getTitle(),
							accessValidator.isCreator(lecture, userId),
							lecture.getStatus().name(),
							lecture.getApprovalStatus().name(),
							lecture.getRejectionReason(),
							lecture.getLectureLocation(),
							lecture.getLectureDate(),
							lecture.getLectureTime(),
							lecture.getApplicationDeadline(),
							lecture.getCreatedAt(),
							lecture.getDurationMinutes(),
							lecture.getLectureEndDateTime(),
							lecture.getTargetGrades(),
							lecture.getTags()
					))
					.toList();
	
			// 라이브만 신청한 강연. 형식은 좌석 신청 강연과 같고, 상태는 LIVE, 신청 시각은 라이브 신청 시각이다.
			List<MyEnrolledLectureResponse> liveAppliedLectures = liveApplicationRepository.findAllByUserIdWithLecture(userId).stream()
					.map(this::toLiveAppliedLecture)
					.toList();

			return new MyLecturesResponse(enrolledLectures, createdLectures, liveAppliedLectures);
		}

		private MyEnrolledLectureResponse toLiveAppliedLecture(LectureLiveApplicationEntity application) {
			LectureEntity lecture = application.getLecture();
			if (lecture.getCreator() == null) {
				throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "강의 생성자 정보가 없습니다.");
			}
			return new MyEnrolledLectureResponse(
					lecture.getId(),
					lecture.getTitle(),
					lecture.getStatus().name(),
					// 사설 강연에서 개설자 수락 전이면 LIVE_REQUESTED다.
					application.isApproved() ? "LIVE" : "LIVE_REQUESTED",
					lecture.getCreator().getName(),
					lecture.getCreator().getStudentNumber(),
					lecture.getLectureLocation(),
					lecture.getLectureDate(),
					lecture.getLectureTime(),
					lecture.getApplicationDeadline(),
					application.getAppliedAt(),
					lecture.getDurationMinutes(),
					lecture.getLectureEndDateTime(),
					lecture.getTargetGrades(),
					lecture.getTags()
			);
		}
	
		@Transactional(readOnly = true)
		public Page<LectureSummaryResponse> getLecturesForDiscord(Pageable pageable) {
			Page<LectureEntity> lectures = lectureRepository.findAllByOrderByCreatedAtDesc(pageable);
			Map<Long, Map<EnrollmentStatus, Long>> enrollmentCountsByLectureId = getEnrollmentCountsByLectureIds(lectures.getContent());

			return lectures.map(lecture -> toLectureSummary(lecture, enrollmentCountsByLectureId, Map.of(), null));
		}
	}