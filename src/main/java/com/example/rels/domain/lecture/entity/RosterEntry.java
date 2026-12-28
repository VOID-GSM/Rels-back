package com.example.rels.domain.lecture.entity;

import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * 1차 명단(금 16:20)에 있던 사람 한 명. 2차 명단을 보낼 때 추가·빠진 인원을 계산하려고 남긴다.
 * 빠진 사람은 이미 신청이 지워져 있어서 이름·학번도 함께 남긴다.
 */
@Embeddable
public class RosterEntry {

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "name", length = 50)
	private String name;

	@Column(name = "student_number", length = 10)
	private String studentNumber;

	/** SEAT(현장 좌석) 또는 LIVE(라이브) */
	@Column(name = "attendance", length = 10, nullable = false)
	private String attendance;

	protected RosterEntry() {
	}

	public RosterEntry(Long userId, String name, String studentNumber, String attendance) {
		this.userId = userId;
		this.name = name;
		this.studentNumber = studentNumber;
		this.attendance = attendance;
	}

	public Long getUserId() {
		return userId;
	}

	public String getName() {
		return name;
	}

	public String getStudentNumber() {
		return studentNumber;
	}

	public String getAttendance() {
		return attendance;
	}

	/** 같은 사람이 같은 방식(현장/라이브)으로 참여하면 같다. 라이브 → 현장으로 옮기면 다른 항목이다. */
	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (!(o instanceof RosterEntry other)) return false;
		return Objects.equals(userId, other.userId) && Objects.equals(attendance, other.attendance);
	}

	@Override
	public int hashCode() {
		return Objects.hash(userId, attendance);
	}
}
