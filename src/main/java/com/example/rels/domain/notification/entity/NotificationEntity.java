package com.example.rels.domain.notification.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.type.SqlTypes;

import com.example.rels.domain.user.entity.UserEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** 웹 알림함의 알림 한 건. 받는 사람마다 한 행이다. */
@Entity
@Table(name = "notifications", indexes = @Index(name = "idx_notifications_user_created", columnList = "user_id, created_at"))
public class NotificationEntity {

	static final int TITLE_MAX_LENGTH = 100;
	static final int MESSAGE_MAX_LENGTH = 500;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private UserEntity user;

	// 종류가 늘어도 DB ENUM을 바꾸지 않도록 문자열 컬럼으로 둔다.
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "type", nullable = false, length = 40)
	private NotificationType type;

	@Column(name = "title", nullable = false, length = TITLE_MAX_LENGTH)
	private String title;

	@Column(name = "message", nullable = false, length = MESSAGE_MAX_LENGTH)
	private String message;

	/** 관련 강연. 알림을 누르면 이동할 곳이다. 강연이 지워져도 알림은 남는다. */
	@Column(name = "lecture_id")
	private Long lectureId;

	@Column(name = "read_at")
	private LocalDateTime readAt;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	protected NotificationEntity() {
	}

	public NotificationEntity(UserEntity user, NotificationType type, String title, String message, Long lectureId) {
		this.user = user;
		this.type = type;
		// 강연 제목이 길거나 여러 개 들어가도 저장이 실패해서 원래 작업까지 롤백되지 않도록 컬럼 길이에 맞춰 자른다.
		this.title = truncate(title, TITLE_MAX_LENGTH);
		this.message = truncate(message, MESSAGE_MAX_LENGTH);
		this.lectureId = lectureId;
	}

	private static String truncate(String value, int maxLength) {
		if (value == null || value.length() <= maxLength) {
			return value;
		}
		return value.substring(0, maxLength - 1) + "…";
	}

	public Long getId() {
		return id;
	}

	public UserEntity getUser() {
		return user;
	}

	public NotificationType getType() {
		return type;
	}

	public String getTitle() {
		return title;
	}

	public String getMessage() {
		return message;
	}

	public Long getLectureId() {
		return lectureId;
	}

	public LocalDateTime getReadAt() {
		return readAt;
	}

	public boolean isRead() {
		return readAt != null;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public void markRead(LocalDateTime at) {
		if (readAt == null) {
			this.readAt = at;
		}
	}
}
