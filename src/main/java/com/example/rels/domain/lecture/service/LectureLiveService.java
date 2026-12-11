package com.example.rels.domain.lecture.service;

import java.time.LocalDateTime;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.lecture.dto.request.LiveStartRequest;
import com.example.rels.domain.lecture.dto.response.LiveStatusResponse;
import com.example.rels.domain.lecture.dto.response.LiveTokenResponse;
import com.example.rels.domain.lecture.entity.ApprovalStatus;
import com.example.rels.domain.lecture.entity.EnrollmentStatus;
import com.example.rels.domain.lecture.entity.LectureEntity;
import com.example.rels.domain.lecture.repository.LectureEnrollmentRepository;
import com.example.rels.domain.lecture.repository.LectureRepository;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;
import com.example.rels.global.livekit.LiveKitClient;

/**
 * 릴스 라이브 켜기·끄기와 입장 토큰.
 * 연사는 강연 시작 10분 전부터 종료 전까지 자유롭게 켜고 끌 수 있고, 종료 시각이 되면 자동으로 꺼진다.
 * 시청은 수강 확정(ENROLLED) 학생과 학생회만 한다.
 */
@Service
public class LectureLiveService {

	static final int OPEN_BEFORE_MINUTES = 10;
	static final int ENDING_SOON_MINUTES = 10;
	/**
	 * 토큰은 방에 들어갈 때만 확인되므로 짧게 준다. 접속 중에는 LiveKit이 연결을 알아서 이어 가고,
	 * 나갔다 다시 들어올 때는 토큰을 새로 받아야 해서 그때 라이브 상태와 수강 확정 여부를 다시 확인한다.
	 */
	private static final int TOKEN_VALID_MINUTES = 10;

	private final LectureAccessValidator accessValidator;
	private final LectureRepository lectureRepository;
	private final LectureEnrollmentRepository lectureEnrollmentRepository;
	private final UserRepository userRepository;
	private final LiveKitClient liveKitClient;

	public LectureLiveService(LectureAccessValidator accessValidator,
							  LectureRepository lectureRepository,
							  LectureEnrollmentRepository lectureEnrollmentRepository,
							  UserRepository userRepository,
							  LiveKitClient liveKitClient) {
		this.accessValidator = accessValidator;
		this.lectureRepository = lectureRepository;
		this.lectureEnrollmentRepository = lectureEnrollmentRepository;
		this.userRepository = userRepository;
		this.liveKitClient = liveKitClient;
	}

	@Transactional(readOnly = true)
	public LiveStatusResponse getStatus(Long lectureId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		accessValidator.validateApprovalVisibility(lecture, userId, role);
		return toStatus(lecture, SchoolTime.now());
	}

	/** 연사만 켠다. 이미 켜져 있으면 모드만 바꾼다. */
	@Transactional
	public LiveStatusResponse start(Long lectureId, Long userId, LiveStartRequest request) {
		LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);
		if (!lecture.isSpeaker(userId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "연사만 라이브를 켤 수 있습니다.");
		}
		if (lecture.getApprovalStatus() != ApprovalStatus.APPROVED) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "승인된 강연만 라이브를 켤 수 있습니다.");
		}
		if (!liveKitClient.isConfigured()) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "라이브 서버가 아직 준비되지 않았습니다.");
		}
		LocalDateTime now = SchoolTime.now();
		LocalDateTime start = lecture.getLectureStartDateTime();
		LocalDateTime end = lecture.getLectureEndDateTime();
		if (start == null || now.isBefore(start.minusMinutes(OPEN_BEFORE_MINUTES))) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "라이브는 강연 시작 10분 전부터 켤 수 있습니다.");
		}
		if (!now.isBefore(end)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "강연이 끝나 라이브를 켤 수 없습니다.");
		}
		lecture.startLive(request.mode(), now);
		return toStatus(lecture, now);
	}

	/** 연사나 학생회가 끈다. 방을 닫아 보던 사람을 내보낸다. 이미 꺼져 있으면 그대로 둔다. */
	@Transactional
	public LiveStatusResponse end(Long lectureId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLectureForUpdate(lectureId);
		if (role != Role.ADMIN && !lecture.isSpeaker(userId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "연사 또는 학생회만 라이브를 끌 수 있습니다.");
		}
		if (lecture.isLiveOn()) {
			lecture.endLive();
			closeRoomAfterCommit(lectureId);
		}
		return toStatus(lecture, SchoolTime.now());
	}

	/** 라이브가 켜져 있을 때만 준다. 연사는 송출, 수강 확정 학생과 학생회는 시청만 한다. */
	@Transactional(readOnly = true)
	public LiveTokenResponse issueToken(Long lectureId, Long userId, Role role) {
		LectureEntity lecture = accessValidator.requireLecture(lectureId);
		LocalDateTime now = SchoolTime.now();
		if (!isLive(lecture, now)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "라이브가 꺼져 있습니다.");
		}
		boolean speaker = lecture.isSpeaker(userId);
		if (!speaker && role != Role.ADMIN && !isEnrolled(lectureId, userId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "수강 신청이 확정된 학생만 라이브를 볼 수 있습니다.");
		}
		UserEntity user = userRepository.findById(userId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));

		LocalDateTime expiresAt = earlier(now.plusMinutes(TOKEN_VALID_MINUTES), lecture.getLectureEndDateTime());
		String room = roomName(lectureId);
		String token = liveKitClient.createJoinToken(room, String.valueOf(userId), displayName(user), speaker,
				SchoolTime.toInstant(expiresAt));
		return new LiveTokenResponse(liveKitClient.getUrl(), token, room, speaker, expiresAt);
	}

	/**
	 * 켜져 있으면 안 되는 라이브를 끈다. 스케줄러가 부른다.
	 * 종료 시각이 지났을 때뿐 아니라, 라이브 중에 일정이 바뀌어 켤 수 있는 시간을 벗어났거나 승인이 취소된 경우도 끈다.
	 */
	@Transactional
	public int endExpiredLives() {
		LocalDateTime now = SchoolTime.now();
		int ended = 0;
		for (LectureEntity lecture : lectureRepository.findAllByLiveOnTrue()) {
			if (!isLive(lecture, now)) {
				lecture.endLive();
				closeRoomAfterCommit(lecture.getId());
				ended++;
			}
		}
		return ended;
	}

	/** 강연을 지울 때 라이브가 켜져 있으면 커밋 뒤에 방을 닫아 보던 사람을 내보낸다. */
	public void closeRoomIfLive(LectureEntity lecture) {
		if (lecture.isLiveOn()) {
			closeRoomAfterCommit(lecture.getId());
		}
	}

	static String roomName(Long lectureId) {
		return "lecture-" + lectureId;
	}

	private LiveStatusResponse toStatus(LectureEntity lecture, LocalDateTime now) {
		LocalDateTime start = lecture.getLectureStartDateTime();
		LocalDateTime end = lecture.getLectureEndDateTime();
		boolean live = isLive(lecture, now);
		boolean endingSoon = live && !now.isBefore(end.minusMinutes(ENDING_SOON_MINUTES));
		return new LiveStatusResponse(
				live,
				live && lecture.getLiveMode() != null ? lecture.getLiveMode().name() : null,
				live ? lecture.getLiveStartedAt() : null,
				start == null ? null : start.minusMinutes(OPEN_BEFORE_MINUTES),
				end,
				endingSoon);
	}

	/**
	 * 켜져 있고, 승인된 강연이고, 지금이 켤 수 있는 시간(시작 10분 전 ~ 종료) 안일 때만 라이브로 본다.
	 * 라이브 중에 일정이 바뀌거나 승인이 취소되면 스케줄러가 끄기 전에도 바로 꺼진 것으로 보고 토큰도 주지 않는다.
	 */
	private boolean isLive(LectureEntity lecture, LocalDateTime now) {
		return lecture.isLiveOn()
				&& lecture.getApprovalStatus() == ApprovalStatus.APPROVED
				&& isWithinLiveWindow(lecture, now);
	}

	private boolean isWithinLiveWindow(LectureEntity lecture, LocalDateTime now) {
		LocalDateTime start = lecture.getLectureStartDateTime();
		LocalDateTime end = lecture.getLectureEndDateTime();
		return start != null && end != null
				&& !now.isBefore(start.minusMinutes(OPEN_BEFORE_MINUTES))
				&& now.isBefore(end);
	}

	private static LocalDateTime earlier(LocalDateTime a, LocalDateTime b) {
		return a.isBefore(b) ? a : b;
	}

	private boolean isEnrolled(Long lectureId, Long userId) {
		return lectureEnrollmentRepository.findByLectureIdAndUserId(lectureId, userId)
				.map(enrollment -> enrollment.getStatus() == EnrollmentStatus.ENROLLED)
				.orElse(false);
	}

	private String displayName(UserEntity user) {
		String studentNumber = user.getStudentNumber();
		return studentNumber == null || studentNumber.isBlank() ? user.getName() : studentNumber + " " + user.getName();
	}

	private void closeRoomAfterCommit(Long lectureId) {
		String room = roomName(lectureId);
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			liveKitClient.closeRoom(room);
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				liveKitClient.closeRoom(room);
			}
		});
	}
}
