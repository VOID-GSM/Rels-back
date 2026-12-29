package com.example.rels.domain.notification.controller;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.rels.domain.notification.dto.NotificationResponse;
import com.example.rels.domain.notification.dto.UnreadCountResponse;
import com.example.rels.domain.notification.service.NotificationService;
import com.example.rels.global.security.AuthenticatedUser;

/** 웹 알림함. 로그인한 사람 본인의 알림만 다룬다. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

	private final NotificationService notificationService;

	public NotificationController(NotificationService notificationService) {
		this.notificationService = notificationService;
	}

	/** 최신순 목록. 정렬은 서버가 정한다. */
	@GetMapping
	public Page<NotificationResponse> getNotifications(
			@AuthenticationPrincipal AuthenticatedUser currentUser,
			@PageableDefault(size = 20) Pageable pageable) {
		return notificationService.getNotifications(requireUser(currentUser).userId(), pageable);
	}

	@GetMapping("/unread-count")
	public UnreadCountResponse getUnreadCount(@AuthenticationPrincipal AuthenticatedUser currentUser) {
		return notificationService.getUnreadCount(requireUser(currentUser).userId());
	}

	@PatchMapping("/{notificationId}/read")
	public ResponseEntity<Void> markRead(
			@PathVariable Long notificationId,
			@AuthenticationPrincipal AuthenticatedUser currentUser) {
		notificationService.markRead(notificationId, requireUser(currentUser).userId());
		return ResponseEntity.noContent().build();
	}

	@PatchMapping("/read-all")
	public ResponseEntity<Void> markAllRead(@AuthenticationPrincipal AuthenticatedUser currentUser) {
		notificationService.markAllRead(requireUser(currentUser).userId());
		return ResponseEntity.noContent().build();
	}

	private AuthenticatedUser requireUser(AuthenticatedUser currentUser) {
		if (currentUser == null) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "인증 정보가 필요합니다.");
		}
		return currentUser;
	}
}
