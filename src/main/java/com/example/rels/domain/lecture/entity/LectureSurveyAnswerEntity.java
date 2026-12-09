package com.example.rels.domain.lecture.entity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import com.example.rels.domain.user.entity.UserEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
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
 * 질문 하나에 대한 청자 한 명의 답. 형식에 맞는 칸 하나만 채운다.
 */
@Entity
@Table(name = "lecture_survey_answers",
		uniqueConstraints = @UniqueConstraint(columnNames = {"question_id", "user_id"}))
public class LectureSurveyAnswerEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "question_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private LectureSurveyQuestionEntity question;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id", nullable = false)
	private UserEntity user;

	/** CHECKLIST에서 고른 선택지 */
	@Convert(converter = SurveyOptionsConverter.class)
	@Column(name = "selected_options", columnDefinition = "TEXT")
	private List<String> selectedOptions = new ArrayList<>();

	/** SCORE 점수 */
	private Integer score;

	/** TEXT 답 */
	@Column(name = "text_answer", length = 500)
	private String textAnswer;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	protected LectureSurveyAnswerEntity() {
	}

	public LectureSurveyAnswerEntity(LectureSurveyQuestionEntity question, UserEntity user,
									 List<String> selectedOptions, Integer score, String textAnswer) {
		this.question = question;
		this.user = user;
		this.selectedOptions = selectedOptions == null ? new ArrayList<>() : new ArrayList<>(selectedOptions);
		this.score = score;
		this.textAnswer = textAnswer;
	}

	public Long getId() {
		return id;
	}

	public LectureSurveyQuestionEntity getQuestion() {
		return question;
	}

	public UserEntity getUser() {
		return user;
	}

	public List<String> getSelectedOptions() {
		return selectedOptions == null ? List.of() : List.copyOf(selectedOptions);
	}

	public Integer getScore() {
		return score;
	}

	public String getTextAnswer() {
		return textAnswer;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}
}
