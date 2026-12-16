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
}
