package com.example.rels.domain.lecture.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import com.example.rels.domain.user.entity.UserEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * 라이브 시청 신청. 좌석을 차지하지 않고 인원 제한도 없다.
 * 좌석 신청(수강 신청)이 확정된 학생은 신청 없이도 라이브를 볼 수 있어서 여기에 넣지 않는다.
 */
@Entity
@Table(name = "lecture_live_applications",
		uniqueConstraints = @UniqueConstraint(columnNames = {"lecture_id", "user_id"}))
public class LectureLiveApplicationEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "lecture_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private LectureEntity lecture;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id", nullable = false)
	private UserEntity user;

	@CreationTimestamp
	@Column(name = "applied_at", nullable = false, updatable = false)
	private LocalDateTime appliedAt;

	/**
	 * 사설 강연에서 개설자의 수락을 기다리는 중이면 true. 수락되면 false가 된다.
	 * 이 컬럼이 생기기 전 신청은 null이라 수락된 것으로 본다(기존 신청이 막히지 않게 "대기 여부"로 둔다).
	 */
	@Column(name = "awaiting_approval")
	private Boolean awaitingApproval;

	protected LectureLiveApplicationEntity() {
	}

	public LectureLiveApplicationEntity(LectureEntity lecture, UserEntity user) {
		this.lecture = lecture;
		this.user = user;
	}

	public Long getId() {
		return id;
	}

	public LectureEntity getLecture() {
		return lecture;
	}

	public UserEntity getUser() {
		return user;
	}

	public LocalDateTime getAppliedAt() {
		return appliedAt;
	}

	public boolean isApproved() {
		return !Boolean.TRUE.equals(awaitingApproval);
	}

	/** 사설 강연 신청은 개설자가 수락할 때까지 대기로 둔다. */
	public void markAwaitingApproval() {
		this.awaitingApproval = true;
	}

	public void approve() {
		this.awaitingApproval = false;
	}
}
