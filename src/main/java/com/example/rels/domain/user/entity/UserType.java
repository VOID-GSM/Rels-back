package com.example.rels.domain.user.entity;

/** 사용자 구분. 학생은 DataGSM, 선생님·졸업생은 구글·카카오로 가입한다. */
public enum UserType {
	STUDENT,
	TEACHER,
	GRADUATE
}
