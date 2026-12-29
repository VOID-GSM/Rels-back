package com.example.rels.domain.lecture.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UpdateTimestamp;

import com.example.rels.domain.user.entity.UserEntity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "lectures")
// 바뀐 컬럼만 UPDATE한다. 디스코드 알림 스케줄러가 알림 시각만 남길 때,
// 같은 순간 수강 신청 트랜잭션이 바꾼 상태(status)를 예전 값으로 덮어쓰지 않게 하기 위해서다.
@DynamicUpdate
public class LectureEntity {

	@ElementCollection
	@CollectionTable(name = "lecture_capacity_by_grade", joinColumns = @JoinColumn(name = "lecture_id"))
	@MapKeyColumn(name = "grade")
	@Column(name = "capacity")
	private Map<Integer, Integer> capacityByGrade = new HashMap<>();

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 100)
	private String title;

	@Column(nullable = false, columnDefinition = "TEXT")
	private String description;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "creator_id", nullable = false)
	private UserEntity creator;

	@ManyToMany(fetch = FetchType.LAZY)
	@JoinTable(name = "lecture_speakers",
			joinColumns = @JoinColumn(name = "lecture_id"),
			inverseJoinColumns = @JoinColumn(name = "user_id"))
	private Set<UserEntity> speakers = new LinkedHashSet<>();

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private LectureStatus status;

	@Column(name = "lecture_location", length = 255)
	private String lectureLocation;

	@Column(name = "lecture_date")
	private LocalDate lectureDate;

	@Column(name = "lecture_time")
	private LocalTime lectureTime;

	@Column(name = "application_deadline")
	private LocalDateTime applicationDeadline;

	/** 강연자가 정한 신청 시작 시각. 비어 있으면 승인한 날 16:20 규칙을 따른다. */
	@Column(name = "application_open_at")
	private LocalDateTime applicationOpenAt;

	public static final int DEFAULT_DURATION_MINUTES = 60;

	/** 강연 진행 시간(분). 60 또는 120. 이 기능 전에 만든 강연은 비어 있어 60분으로 본다. */
	@Column(name = "duration_minutes")
	private Integer durationMinutes;

	/** 연사가 정한 중점 학년(추천 대상). 신청을 막지는 않는다. 비어 있으면 전체 학년이다. */
	@Convert(converter = TargetGradesConverter.class)
	@Column(name = "target_grades", length = 20)
	private Set<Integer> targetGrades = new TreeSet<>();

	/** 발표 분류 자유 태그. 입력한 순서를 유지한다. */
	@Convert(converter = LectureTagsConverter.class)
	@Column(name = "tags", length = 500)
	private List<String> tags = new ArrayList<>();

	/** 사전질문을 받는지. 컬럼 추가 전 강연은 null이라 받지 않는 것으로 본다. */
	@Column(name = "pre_question_enabled")
	private Boolean preQuestionEnabled;

	/** 릴스 라이브가 켜져 있는지. 컬럼 추가 전 강연은 null이라 꺼진 것으로 본다. */
	@Column(name = "live_on")
	private Boolean liveOn;

	/** 지금 방송 중인 송출 방식. 방송을 켤 때마다 바뀐다. */
	@Enumerated(EnumType.STRING)
	@Column(name = "live_mode", length = 20)
	private LiveMode liveMode;

	/** 강연 개설 때 정한 송출 방식. 방송을 켤 때 따로 정하지 않으면 이 값으로 켠다. 비어 있으면 BOTH로 본다. */
	@Enumerated(EnumType.STRING)
	@Column(name = "live_mode_setting", length = 20)
	private LiveMode liveModeSetting;

	/** 가장 최근에 라이브를 켠 시각. */
	@Column(name = "live_started_at")
	private LocalDateTime liveStartedAt;

	/* 디스코드 알림을 보낸(또는 보내지 않고 넘긴) 시각. 한 번만 보내기 위해 남긴다. */
	@Column(name = "open_notified_at")
	private LocalDateTime openNotifiedAt;

	@Column(name = "confirmed_notified_at")
	private LocalDateTime confirmedNotifiedAt;

	@Column(name = "roster_notified_at")
	private LocalDateTime rosterNotifiedAt;

	@Column(name = "reminder_notified_at")
	private LocalDateTime reminderNotifiedAt;

	@Column(name = "ended_notified_at")
	private LocalDateTime endedNotifiedAt;

	@Column(name = "total_capacity")
	private Integer totalCapacity;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "approval_status", nullable = false)
	private ApprovalStatus approvalStatus = ApprovalStatus.PENDING;

	@Column(name = "rejection_reason")
	private String rejectionReason;

	@Column(name = "approved_at")
	private LocalDateTime approvedAt;

	/** 강연 종류. 이 컬럼이 생기기 전 강연은 비어 있어 SPECIAL(기존 방식)로 본다. */
	@Enumerated(EnumType.STRING)
	@Column(name = "lecture_type", length = 20)
	private LectureType lectureType;

	/* 정규 릴스 주간 일정(학교 시각). 개설할 때 WeeklySchedule로 정해지고 바뀌지 않는다. 특별 강연은 비어 있다. */
	@Column(name = "approval_deadline")
	private LocalDateTime approvalDeadline;

	@Column(name = "additional_open_at")
	private LocalDateTime additionalOpenAt;

	@Column(name = "additional_deadline")
	private LocalDateTime additionalDeadline;

	/** 라이브로만 하는 강연인지. 장소·좌석 없이 라이브 신청만 받는다. 컬럼 추가 전 강연은 null이라 아닌 것으로 본다. */
	@Column(name = "live_only")
	private Boolean liveOnly;

	/**
	 * 개설이 확정된 시각(현장 좌석 확정이 10명에 처음 닿은 때. 라이브 전용 강연은 라이브 신청 10명).
	 * 한 번 확정되면 인원이 줄어도 확정을 유지한다.
	 * 컬럼 추가 전 강연은 비어 있고, 상태 동기화 때 인원이 10명 이상이면 채워진다.
	 */
	@Column(name = "confirmed_at")
	private LocalDateTime confirmedAt;

	/* 정규 릴스 디스코드 알림을 보낸(또는 보내지 않고 넘긴) 시각. */
	@Column(name = "additional_open_notified_at")
	private LocalDateTime additionalOpenNotifiedAt;

	@Column(name = "second_roster_notified_at")
	private LocalDateTime secondRosterNotifiedAt;

	/* 웹 알림함 알림을 보낸(또는 보내지 않고 넘긴) 시각. 디스코드 알림과 따로 남긴다. */
	@Column(name = "web_confirmed_notified_at")
	private LocalDateTime webConfirmedNotifiedAt;

	@Column(name = "web_additional_open_notified_at")
	private LocalDateTime webAdditionalOpenNotifiedAt;

	@Column(name = "web_reminder_notified_at")
	private LocalDateTime webReminderNotifiedAt;

	/** 1차 명단을 보낼 때의 현장·라이브 명단. 2차 명단의 추가·빠진 인원 계산에 쓴다. */
	@ElementCollection
	@CollectionTable(name = "lecture_first_roster", joinColumns = @JoinColumn(name = "lecture_id"))
	private List<RosterEntry> firstRoster = new ArrayList<>();

	protected LectureEntity() {
	}

	public LectureEntity(String title, String description, UserEntity creator, String lectureLocation, LocalDate lectureDate, LocalTime lectureTime, LocalDateTime applicationDeadline, Integer totalCapacity) {
		this.title = title;
		this.description = description;
		this.creator = creator;
		this.speakers.add(creator);
		this.status = LectureStatus.OPEN;
		this.capacityByGrade = new HashMap<>();
		this.lectureLocation = lectureLocation;
		this.lectureDate = lectureDate;
		this.lectureTime = lectureTime;
		this.applicationDeadline = applicationDeadline;
		this.totalCapacity = totalCapacity;
	}

	public LectureEntity(String title, String description, UserEntity creator) {
		this(title, description, creator, null, null, null, null, null);
	}

	public Map<Integer, Integer> getCapacityByGrade() {
		return capacityByGrade == null ? Map.of() : capacityByGrade;
	}

	public void setCapacityByGrade(Map<Integer, Integer> capacityByGrade) {
		if (this.capacityByGrade == null) {
			this.capacityByGrade = new HashMap<>();
		}
		this.capacityByGrade.clear();
		if (capacityByGrade != null && !capacityByGrade.isEmpty()) {
			this.capacityByGrade.putAll(capacityByGrade);
		}
	}

	public Long getId() {
		return id;
	}

	public String getTitle() {
		return title;
	}

	public String getDescription() {
		return description;
	}

	public UserEntity getCreator() {
		return creator;
	}

	public Set<UserEntity> getSpeakers() {
		return Set.copyOf(speakers);
	}

	public boolean isSpeaker(Long userId) {
		return userId != null && speakers.stream().anyMatch(speaker -> speaker.getId().equals(userId));
	}

	public void updateSpeakers(Set<UserEntity> speakers) {
		this.speakers.clear();
		this.speakers.add(creator);
		if (speakers != null) {
			this.speakers.addAll(speakers);
		}
	}

	public LectureStatus getStatus() {
		return status;
	}

	public String getLectureLocation() {
		return lectureLocation;
	}

	public LocalDate getLectureDate() {
		return lectureDate;
	}

	public LocalTime getLectureTime() {
		return lectureTime;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public LocalDateTime getApplicationDeadline() {
		return applicationDeadline;
	}

	public LocalDateTime getApplicationOpenAt() {
		return applicationOpenAt;
	}

	public void updateApplicationOpenAt(LocalDateTime applicationOpenAt) {
		this.applicationOpenAt = applicationOpenAt;
	}

	public int getDurationMinutes() {
		return durationMinutes == null ? DEFAULT_DURATION_MINUTES : durationMinutes;
	}

	public void updateDurationMinutes(Integer durationMinutes) {
		this.durationMinutes = durationMinutes;
	}

	/** 오름차순으로 정렬된 중점 학년. 비어 있으면 전체 학년이다. */
	public List<Integer> getTargetGrades() {
		return targetGrades == null ? List.of() : List.copyOf(new TreeSet<>(targetGrades));
	}

	// 컬렉션을 직접 고치지 않고 새로 바꿔 끼워서, 변경 감지가 항상 바뀐 값을 알아채게 한다.
	public void updateTargetGrades(Collection<Integer> targetGrades) {
		this.targetGrades = targetGrades == null ? new TreeSet<>() : new TreeSet<>(targetGrades);
	}

	public List<String> getTags() {
		return tags == null ? List.of() : List.copyOf(tags);
	}

	public void updateTags(List<String> tags) {
		this.tags = tags == null ? new ArrayList<>() : new ArrayList<>(tags);
	}

	public boolean isPreQuestionEnabled() {
		return Boolean.TRUE.equals(preQuestionEnabled);
	}

	public void updatePreQuestionEnabled(boolean preQuestionEnabled) {
		this.preQuestionEnabled = preQuestionEnabled;
	}

	public boolean isLiveOn() {
		return Boolean.TRUE.equals(liveOn);
	}

	public LiveMode getLiveMode() {
		return liveMode;
	}

	public LiveMode getLiveModeSetting() {
		return liveModeSetting == null ? LiveMode.BOTH : liveModeSetting;
	}

	public void updateLiveModeSetting(LiveMode liveModeSetting) {
		this.liveModeSetting = liveModeSetting;
	}

	public LocalDateTime getLiveStartedAt() {
		return liveStartedAt;
	}

	/** 라이브를 켠다. 이미 켜져 있으면 모드만 바꾸고 켠 시각은 그대로 둔다. */
	public void startLive(LiveMode mode, LocalDateTime now) {
		if (!isLiveOn()) {
			this.liveStartedAt = now;
		}
		this.liveOn = true;
		this.liveMode = mode;
	}

	public void endLive() {
		this.liveOn = false;
	}

	public LocalDateTime getLectureStartDateTime() {
		if (lectureDate == null || lectureTime == null) {
			return null;
		}
		return lectureDate.atTime(lectureTime);
	}

	public LocalDateTime getLectureEndDateTime() {
		LocalDateTime start = getLectureStartDateTime();
		return start == null ? null : start.plusMinutes(getDurationMinutes());
	}

	public LocalDateTime getOpenNotifiedAt() {
		return openNotifiedAt;
	}

	public LocalDateTime getConfirmedNotifiedAt() {
		return confirmedNotifiedAt;
	}

	public LocalDateTime getRosterNotifiedAt() {
		return rosterNotifiedAt;
	}

	public LocalDateTime getReminderNotifiedAt() {
		return reminderNotifiedAt;
	}

	public LocalDateTime getEndedNotifiedAt() {
		return endedNotifiedAt;
	}

	public void markOpenNotified(LocalDateTime at) {
		this.openNotifiedAt = at;
	}

	public void markConfirmedNotified(LocalDateTime at) {
		this.confirmedNotifiedAt = at;
	}

	public void markRosterNotified(LocalDateTime at) {
		this.rosterNotifiedAt = at;
	}

	public void markReminderNotified(LocalDateTime at) {
		this.reminderNotifiedAt = at;
	}

	public void markEndedNotified(LocalDateTime at) {
		this.endedNotifiedAt = at;
	}

	public Integer getTotalCapacity() {
		return totalCapacity;
	}

	public void updateBasicInfo(String title, String description) {
		this.title = title;
		this.description = description;
	}

	public void confirm() {
		this.status = LectureStatus.CONFIRMED;
	}

	public void close() {
		this.status = LectureStatus.CLOSE;
	}

	public void updateAllDetails(String title, String description, Map<Integer, Integer> capacityByGrade, Integer totalCapacity, String lectureLocation, LocalDate lectureDate, LocalTime lectureTime, LocalDateTime applicationDeadline) {
		this.title = title;
		this.description = description;
		setCapacityByGrade(capacityByGrade);
		this.totalCapacity = totalCapacity;
		this.lectureLocation = lectureLocation;
		this.lectureDate = lectureDate;
		this.lectureTime = lectureTime;
		this.applicationDeadline = applicationDeadline;
	}

	public void setStatus(LectureStatus status) {
		this.status = status;
	}

	public ApprovalStatus getApprovalStatus() {
		return approvalStatus;
	}

	public String getRejectionReason() {
		return rejectionReason;
	}

	public LocalDateTime getApprovedAt() {
		return approvedAt;
	}

	public void updateApprovalStatus(ApprovalStatus approvalStatus, String rejectionReason) {
		this.approvalStatus = approvalStatus;
		this.rejectionReason = rejectionReason;
		if (approvalStatus == ApprovalStatus.APPROVED) {
			this.approvedAt = LocalDateTime.now();
		}
	}

	public void open() {
		this.status = LectureStatus.OPEN;
	}

	public LectureType getLectureType() {
		return lectureType == null ? LectureType.SPECIAL : lectureType;
	}

	public boolean isRegular() {
		return getLectureType() == LectureType.REGULAR;
	}

	public void markSpecial() {
		this.lectureType = LectureType.SPECIAL;
	}

	public boolean isPrivate() {
		return getLectureType() == LectureType.PRIVATE;
	}

	/** 사설 강연으로 정한다. 학생회 승인 없이 바로 공개되도록 승인 상태로 둔다. */
	public void markPrivate() {
		this.lectureType = LectureType.PRIVATE;
		this.approvalStatus = ApprovalStatus.APPROVED;
		this.approvedAt = LocalDateTime.now();
	}

	/**
	 * 정규 릴스로 정하고 주간 일정을 넣는다. 1차 신청 시작·마감은 기존 신청 시작·마감 컬럼에 넣어서
	 * 신청 시작 알림과 1차 명단 알림이 기존 로직 그대로 동작하게 한다.
	 */
	public void applyWeeklyPlan(LocalDateTime approvalDeadline, LocalDateTime firstOpenAt, LocalDateTime firstDeadline,
								LocalDateTime additionalOpenAt, LocalDateTime additionalDeadline,
								LocalDate lectureDate, LocalTime lectureTime, int durationMinutes) {
		this.lectureType = LectureType.REGULAR;
		this.approvalDeadline = approvalDeadline;
		this.applicationOpenAt = firstOpenAt;
		this.applicationDeadline = firstDeadline;
		this.additionalOpenAt = additionalOpenAt;
		this.additionalDeadline = additionalDeadline;
		this.lectureDate = lectureDate;
		this.lectureTime = lectureTime;
		this.durationMinutes = durationMinutes;
	}

	public LocalDateTime getApprovalDeadline() {
		return approvalDeadline;
	}

	public LocalDateTime getAdditionalOpenAt() {
		return additionalOpenAt;
	}

	public LocalDateTime getAdditionalDeadline() {
		return additionalDeadline;
	}

	public boolean isLiveOnly() {
		return Boolean.TRUE.equals(liveOnly);
	}

	public void updateLiveOnly(boolean liveOnly) {
		this.liveOnly = liveOnly;
	}

	public boolean isConfirmed() {
		return confirmedAt != null;
	}

	public LocalDateTime getConfirmedAt() {
		return confirmedAt;
	}

	public void markConfirmed(LocalDateTime at) {
		this.confirmedAt = at;
	}

	public LocalDateTime getAdditionalOpenNotifiedAt() {
		return additionalOpenNotifiedAt;
	}

	public void markAdditionalOpenNotified(LocalDateTime at) {
		this.additionalOpenNotifiedAt = at;
	}

	public LocalDateTime getSecondRosterNotifiedAt() {
		return secondRosterNotifiedAt;
	}

	public void markSecondRosterNotified(LocalDateTime at) {
		this.secondRosterNotifiedAt = at;
	}

	public LocalDateTime getWebConfirmedNotifiedAt() {
		return webConfirmedNotifiedAt;
	}

	public void markWebConfirmedNotified(LocalDateTime at) {
		this.webConfirmedNotifiedAt = at;
	}

	public LocalDateTime getWebAdditionalOpenNotifiedAt() {
		return webAdditionalOpenNotifiedAt;
	}

	public void markWebAdditionalOpenNotified(LocalDateTime at) {
		this.webAdditionalOpenNotifiedAt = at;
	}

	public LocalDateTime getWebReminderNotifiedAt() {
		return webReminderNotifiedAt;
	}

	public void markWebReminderNotified(LocalDateTime at) {
		this.webReminderNotifiedAt = at;
	}

	public List<RosterEntry> getFirstRoster() {
		return firstRoster == null ? List.of() : List.copyOf(firstRoster);
	}

	public void saveFirstRoster(List<RosterEntry> roster) {
		if (this.firstRoster == null) {
			this.firstRoster = new ArrayList<>();
		}
		this.firstRoster.clear();
		this.firstRoster.addAll(roster);
	}
}