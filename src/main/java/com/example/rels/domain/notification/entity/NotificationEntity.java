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

	@Column(name = "title", nullable = false, length = 100)
	private String title;

	@Column(name = "message", nullable = false, length = 500)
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
		this.title = title;
		this.message = message;
		this.lectureId = lectureId;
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
