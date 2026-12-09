package com.example.rels.domain.lecture.entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * 연사가 강연에 붙이는 질문(체크리스트, 점수, 주관식). 청자가 강연 시작 전에 답한다.
 */
@Entity
@Table(name = "lecture_survey_questions")
public class LectureSurveyQuestionEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "lecture_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private LectureEntity lecture;

	/** 화면에 보여 줄 순서(0부터). */
	@Column(name = "sort_order", nullable = false)
	private int sortOrder;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private SurveyQuestionType type;

	@Column(nullable = false, length = 100)
	private String title;

	/** CHECKLIST 선택지. 다른 형식이면 비어 있다. */
	@Convert(converter = SurveyOptionsConverter.class)
	@Column(columnDefinition = "TEXT")
	private List<String> options = new ArrayList<>();

	/** SCORE 양 끝 설명(예: 처음 봐요 ~ 자신 있어요). 다른 형식이면 null이다. */
	@Column(name = "min_label", length = 30)
	private String minLabel;

	@Column(name = "max_label", length = 30)
	private String maxLabel;

	protected LectureSurveyQuestionEntity() {
	}

	public LectureSurveyQuestionEntity(LectureEntity lecture) {
		this.lecture = lecture;
	}

	public Long getId() {
		return id;
	}

	public LectureEntity getLecture() {
		return lecture;
	}

	public int getSortOrder() {
		return sortOrder;
	}

	public SurveyQuestionType getType() {
		return type;
	}

	public String getTitle() {
		return title;
	}

	public List<String> getOptions() {
		return options == null ? List.of() : List.copyOf(options);
	}

	public String getMinLabel() {
		return minLabel;
	}

	public String getMaxLabel() {
		return maxLabel;
	}

	/** 보이는 내용(순서 포함)이 요청과 같은지 본다. 강연 시작 뒤 변경을 막을 때 쓴다. */
	public boolean hasSameContent(int sortOrder, SurveyQuestionType type, String title, List<String> options,
								  String minLabel, String maxLabel) {
		return this.sortOrder == sortOrder
				&& this.type == type
				&& Objects.equals(this.title, title)
				&& getOptions().equals(options)
				&& Objects.equals(this.minLabel, minLabel)
				&& Objects.equals(this.maxLabel, maxLabel);
	}

	/**
	 * 질문 내용을 바꾼다. 형식이 바뀌거나 기존 선택지가 빠지면 기존 답변과 맞지 않게 되므로 true를 돌려준다.
	 * 선택지 순서만 바뀌거나 선택지가 추가되기만 하면 답변을 그대로 쓸 수 있다.
	 */
	public boolean update(int sortOrder, SurveyQuestionType type, String title, List<String> options,
						  String minLabel, String maxLabel) {
		boolean answerShapeChanged = this.type != null
				&& (this.type != type || !new HashSet<>(options).containsAll(getOptions()));
		this.sortOrder = sortOrder;
		this.type = type;
		this.title = title;
		this.options = new ArrayList<>(options);
		this.minLabel = minLabel;
		this.maxLabel = maxLabel;
		return answerShapeChanged;
	}
}
