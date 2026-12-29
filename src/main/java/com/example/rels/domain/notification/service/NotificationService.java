package com.example.rels.domain.notification.service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.notification.dto.NotificationResponse;
import com.example.rels.domain.notification.dto.UnreadCountResponse;
import com.example.rels.domain.notification.entity.NotificationEntity;
import com.example.rels.domain.notification.entity.NotificationType;
import com.example.rels.domain.notification.repository.NotificationRepository;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.repository.UserRepository;
import com.example.rels.domain.user.repository.UserRepository.StudentNumberView;

/**
 * 웹 알림함. 알림을 만드는 쪽(강연 서비스·스케줄러)의 트랜잭션 안에서 저장해서, 그 작업이 롤백되면 알림도 남지 않는다.
 * 디스코드 알림과는 따로 동작한다.
 */
@Service
public class NotificationService {

	/** 목록 한 번에 최대 몇 건까지 주는지. 큰 size 요청으로 한꺼번에 읽지 않게 막는다. */
	private static final int MAX_PAGE_SIZE = 50;

	private final NotificationRepository notificationRepository;
	private final UserRepository userRepository;

	public NotificationService(NotificationRepository notificationRepository, UserRepository userRepository) {
		this.notificationRepository = notificationRepository;
		this.userRepository = userRepository;
	}

	/** 여러 사람에게 같은 알림을 보낸다. 같은 사람은 한 번만 받는다. */
	@Transactional
	public void notify(Collection<Long> userIds, NotificationType type, String title, String message, Long lectureId) {
		if (userIds == null || userIds.isEmpty()) {
			return;
		}
		List<NotificationEntity> notifications = new LinkedHashSet<>(userIds).stream()
				.filter(Objects::nonNull)
				.map(userId -> new NotificationEntity(userRepository.getReferenceById(userId), type, title, message, lectureId))
				.toList();
		notificationRepository.saveAll(notifications);
	}

	@Transactional
	public void notifyAdmins(NotificationType type, String title, String message, Long lectureId) {
		notify(userRepository.findIdsByRole(Role.ADMIN), type, title, message, lectureId);
	}

	/** 학생에게 보낸다. grades가 비어 있으면 전 학년이다. */
	@Transactional
	public void notifyStudents(Collection<Integer> grades, NotificationType type, String title, String message, Long lectureId) {
		List<Long> studentIds = userRepository.findAllStudentsForNotification().stream()
				.filter(student -> grades == null || grades.isEmpty() || grades.contains(gradeOf(student.getStudentNumber())))
				.map(StudentNumberView::getId)
				.toList();
		notify(studentIds, type, title, message, lectureId);
	}

	@Transactional(readOnly = true)
	public Page<NotificationResponse> getNotifications(Long userId, Pageable pageable) {
		// 정렬은 최신순으로 고정한다. 요청의 sort는 무시하고 size는 최대 50건으로 자른다.
		Pageable page = PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE));
		return notificationRepository.findAllByUserIdOrderByCreatedAtDescIdDesc(userId, page)
				.map(NotificationResponse::from);
	}

	@Transactional(readOnly = true)
	public UnreadCountResponse getUnreadCount(Long userId) {
		return new UnreadCountResponse(notificationRepository.countByUserIdAndReadAtIsNull(userId));
	}

	@Transactional
	public void markRead(Long notificationId, Long userId) {
		notificationRepository.findByIdAndUserId(notificationId, userId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "알림을 찾을 수 없습니다."))
				.markRead(LocalDateTime.now());
	}

	@Transactional
	public void markAllRead(Long userId) {
		notificationRepository.markAllRead(userId, LocalDateTime.now());
	}

	/** 만든 지 retentionDays일이 지난 알림을 지운다. 지운 건수를 돌려준다. */
	@Transactional
	public int deleteOlderThan(int retentionDays) {
		return notificationRepository.deleteCreatedBefore(LocalDateTime.now().minusDays(retentionDays));
	}

	private Integer gradeOf(String studentNumber) {
		if (studentNumber == null || studentNumber.isEmpty() || !Character.isDigit(studentNumber.charAt(0))) {
			return null;
		}
		return studentNumber.charAt(0) - '0';
	}
}
