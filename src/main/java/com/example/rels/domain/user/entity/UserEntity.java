package com.example.rels.domain.user.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * 사용자. 학생은 DataGSM으로 바로 가입되고, 선생님·졸업생은 구글·카카오로 가입 신청 후 학생회 승인을 받는다.
 * 기존 학생 행은 새 컬럼(user_type, signup_status)이 비어 있어 학생·승인으로 본다.
 */
@Entity
@Table(name = "users",
		uniqueConstraints = @UniqueConstraint(columnNames = {"oauth_provider", "oauth_provider_id"}))
public class UserEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** 카카오는 이메일을 주지 않을 수 있어 비어 있을 수 있다. */
	@Column(unique = true)
	private String email;

	@Column(nullable = false)
	private String name;

	/** 선생님·졸업생은 학번이 없다. */
	@Column(name = "student_number", length = 10)
	private String studentNumber;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Role role;

	@Enumerated(EnumType.STRING)
	@Column(name = "user_type", length = 20)
	private UserType userType;

	@Enumerated(EnumType.STRING)
	@Column(name = "signup_status", length = 20)
	private SignupStatus signupStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "oauth_provider", length = 20)
	private OAuthProvider oauthProvider;

	@Column(name = "oauth_provider_id", length = 100)
	private String oauthProviderId;

	@Column(name = "signup_requested_at")
	private LocalDateTime signupRequestedAt;

	@Column(name = "signup_rejection_reason", length = 200)
	private String signupRejectionReason;

	/** 첫 로그인 튜토리얼을 끝낸(또는 건너뛴) 시각. 비어 있으면 아직 안 본 것이다. 기기와 상관없이 계정에 남긴다. */
	@Column(name = "tutorial_completed_at")
	private LocalDateTime tutorialCompletedAt;

	protected UserEntity() {
	}

	public UserEntity(String email, String name, String studentNumber, Role role) {
		this.email = email;
		this.name = name;
		this.studentNumber = studentNumber;
		this.role = role;
	}

	/** 구글·카카오 가입 신청. 학생회가 승인하기 전까지 로그인할 수 없다. */
	public static UserEntity signupRequest(OAuthProvider provider, String providerId, String email, String name,
										   UserType userType, LocalDateTime requestedAt) {
		UserEntity user = new UserEntity(email, name, null, Role.USER);
		user.oauthProvider = provider;
		user.oauthProviderId = providerId;
		user.userType = userType;
		user.signupStatus = SignupStatus.PENDING;
		user.signupRequestedAt = requestedAt;
		return user;
	}

	public Long getId() {
		return id;
	}

	public String getEmail() {
		return email;
	}

	public String getName() {
		return name;
	}

	public String getStudentNumber() {
		return studentNumber;
	}

	public Role getRole() {
		return role;
	}

	public void updateProfile(String name, String studentNumber) {
		this.name = name;
		this.studentNumber = studentNumber;
	}

	public void updateProfile(String name, String studentNumber, Role role) {
		this.name = name;
		this.studentNumber = studentNumber;
		this.role = role;
	}

	public UserType getUserType() {
		return userType == null ? UserType.STUDENT : userType;
	}

	public SignupStatus getSignupStatus() {
		return signupStatus == null ? SignupStatus.APPROVED : signupStatus;
	}

	public boolean isStudent() {
		return getUserType() == UserType.STUDENT;
	}

	public boolean isApproved() {
		return getSignupStatus() == SignupStatus.APPROVED;
	}

	public OAuthProvider getOauthProvider() {
		return oauthProvider;
	}

	public String getOauthProviderId() {
		return oauthProviderId;
	}

	public LocalDateTime getSignupRequestedAt() {
		return signupRequestedAt;
	}

	public String getSignupRejectionReason() {
		return signupRejectionReason;
	}

	/** 승인 대기 중에 다시 내거나, 거절된 뒤 다시 신청한다. 이름과 구분을 새로 받고 승인 대기로 돌린다. */
	public void reapply(String name, UserType userType, LocalDateTime requestedAt) {
		this.name = name;
		this.userType = userType;
		this.signupStatus = SignupStatus.PENDING;
		this.signupRequestedAt = requestedAt;
		this.signupRejectionReason = null;
	}

	/** 학생회의 승인·거절. 거절 사유는 거절할 때만 남긴다. */
	public void decideSignup(SignupStatus status, String rejectionReason) {
		this.signupStatus = status;
		this.signupRejectionReason = status == SignupStatus.REJECTED ? rejectionReason : null;
	}

	public boolean isTutorialCompleted() {
		return tutorialCompletedAt != null;
	}

	/** 이미 끝냈으면 처음 끝낸 시각을 그대로 둔다. */
	public void completeTutorial(LocalDateTime at) {
		if (tutorialCompletedAt == null) {
			this.tutorialCompletedAt = at;
		}
	}
}

