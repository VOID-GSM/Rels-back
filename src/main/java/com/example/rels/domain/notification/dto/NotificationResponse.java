package com.example.rels.domain.notification.dto;

import java.time.LocalDateTime;

import com.example.rels.domain.notification.entity.NotificationEntity;

public record NotificationResponse(
		Long id,
		String type,
		String title,
		String message,
		Long lectureId,
		boolean read,
		LocalDateTime createdAt
) {

	public static NotificationResponse from(NotificationEntity notification) {
		return new NotificationResponse(
				notification.getId(),
				notification.getType().name(),
				notification.getTitle(),
				notification.getMessage(),
				notification.getLectureId(),
				notification.isRead(),
				notification.getCreatedAt());
	}
}
