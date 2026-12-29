package com.example.rels.notification.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.notification.entity.NotificationEntity;
import com.example.rels.domain.notification.entity.NotificationType;
import com.example.rels.domain.notification.repository.NotificationRepository;
import com.example.rels.domain.notification.service.NotificationService;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.UserEntity;
import com.example.rels.domain.user.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

	@Mock
	private NotificationRepository notificationRepository;

	@Mock
	private UserRepository userRepository;

	private NotificationService service;

	@BeforeEach
	void setUp() {
		service = new NotificationService(notificationRepository, userRepository);
	}

	private static UserEntity user(Long id, String studentNumber) {
		UserEntity user = new UserEntity(id + "@test.com", "user" + id, studentNumber, Role.USER);
		ReflectionTestUtils.setField(user, "id", id);
		return user;
	}

	private static UserRepository.StudentNumberView student(Long id, String studentNumber) {
		return new UserRepository.StudentNumberView() {
			@Override
			public Long getId() {
				return id;
			}

			@Override
			public String getStudentNumber() {
				return studentNumber;
			}
		};
	}

	@SuppressWarnings("unchecked")
	private List<NotificationEntity> captureSaved() {
		ArgumentCaptor<List<NotificationEntity>> captor = ArgumentCaptor.forClass(List.class);
		verify(notificationRepository).saveAll(captor.capture());
		return captor.getValue();
	}

	@Test
	@DisplayName("같은 사람에게는 한 번만 알림을 만든다.")
	void notifyDeduplicatesRecipients() {
		when(userRepository.getReferenceById(anyLong())).thenAnswer(invocation -> user(invocation.getArgument(0), null));

		service.notify(List.of(1L, 2L, 1L), NotificationType.LECTURE_APPROVED, "제목", "내용", 10L);

		List<NotificationEntity> saved = captureSaved();
		assertEquals(2, saved.size());
		assertEquals(10L, saved.get(0).getLectureId());
		assertFalse(saved.get(0).isRead());
	}

	@Test
	@DisplayName("받는 사람이 없으면 저장하지 않는다.")
	void notifySkipsEmptyRecipients() {
		service.notify(List.of(), NotificationType.LECTURE_APPROVED, "제목", "내용", 10L);

		verify(notificationRepository, never()).saveAll(any());
	}

	@Test
	@DisplayName("학생 알림은 중점 학년만 받고, 학년이 비어 있으면 전 학년이 받는다.")
	void notifyStudentsFiltersByGrade() {
		when(userRepository.findAllStudentsForNotification())
				.thenReturn(List.of(student(1L, "1101"), student(2L, "2101"), student(3L, "3101")));
		when(userRepository.getReferenceById(anyLong())).thenAnswer(invocation -> user(invocation.getArgument(0), null));

		service.notifyStudents(List.of(2, 3), NotificationType.ADDITIONAL_RECRUITMENT_OPENED, "제목", "내용", 10L);

		assertEquals(List.of(2L, 3L), captureSaved().stream().map(n -> n.getUser().getId()).toList());
	}

	@Test
	@DisplayName("제목·내용이 컬럼 길이를 넘으면 잘라서 저장한다.")
	void truncatesLongText() {
		NotificationEntity notification = new NotificationEntity(user(1L, "1101"), NotificationType.APPROVAL_REMINDER,
				"가".repeat(150), "나".repeat(600), null);

		assertEquals(100, notification.getTitle().length());
		assertEquals(500, notification.getMessage().length());
	}

	@Test
	@DisplayName("목록 size는 최대 50건으로 자르고 정렬은 최신순으로 고정한다.")
	void getNotificationsCapsPageSize() {
		when(notificationRepository.findAllByUserIdOrderByCreatedAtDescIdDesc(eq(1L), any()))
				.thenReturn(org.springframework.data.domain.Page.empty());

		service.getNotifications(1L, org.springframework.data.domain.PageRequest.of(0, 500,
				org.springframework.data.domain.Sort.by("title")));

		ArgumentCaptor<org.springframework.data.domain.Pageable> captor =
				ArgumentCaptor.forClass(org.springframework.data.domain.Pageable.class);
		verify(notificationRepository).findAllByUserIdOrderByCreatedAtDescIdDesc(eq(1L), captor.capture());
		assertEquals(50, captor.getValue().getPageSize());
		assertTrue(captor.getValue().getSort().isUnsorted());
	}

	@Test
	@DisplayName("다른 사람의 알림은 읽음 처리할 수 없다.")
	void markReadRejectsOthersNotification() {
		when(notificationRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.empty());

		var exception = assertThrows(ResponseStatusException.class, () -> service.markRead(5L, 1L));

		assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
	}

	@Test
	@DisplayName("내 알림을 읽음 처리하면 읽은 시각이 남는다.")
	void markReadSetsReadAt() {
		NotificationEntity notification = new NotificationEntity(user(1L, "1101"), NotificationType.LECTURE_APPROVED, "제목", "내용", 10L);
		when(notificationRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.of(notification));

		service.markRead(5L, 1L);

		assertTrue(notification.isRead());
	}
}
