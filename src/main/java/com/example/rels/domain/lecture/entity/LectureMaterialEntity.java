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

/**
 * 강연 첨부 자료(PPT, PDF). 파일은 서버 폴더에 두고, DB에는 원래 이름과 저장 이름만 둔다.
 */
@Entity
@Table(name = "lecture_materials")
public class LectureMaterialEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "lecture_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private LectureEntity lecture;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "uploader_id", nullable = false)
	private UserEntity uploader;

	@Column(name = "original_name", nullable = false, length = 255)
	private String originalName;

	/** 서버에 저장한 파일 이름(UUID + 확장자). 원래 이름을 경로에 쓰지 않아 경로 조작을 막는다. */
	@Column(name = "stored_name", nullable = false, unique = true, length = 100)
	private String storedName;

	@Column(name = "content_type", nullable = false, length = 100)
	private String contentType;

	@Column(name = "file_size", nullable = false)
	private long fileSize;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	protected LectureMaterialEntity() {
	}

	public LectureMaterialEntity(LectureEntity lecture, UserEntity uploader, String originalName,
								 String storedName, String contentType, long fileSize) {
		this.lecture = lecture;
		this.uploader = uploader;
		this.originalName = originalName;
		this.storedName = storedName;
		this.contentType = contentType;
		this.fileSize = fileSize;
	}

	public Long getId() {
		return id;
	}

	public LectureEntity getLecture() {
		return lecture;
	}

	public String getOriginalName() {
		return originalName;
	}

	public String getStoredName() {
		return storedName;
	}

	public String getContentType() {
		return contentType;
	}

	public long getFileSize() {
		return fileSize;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}
}
