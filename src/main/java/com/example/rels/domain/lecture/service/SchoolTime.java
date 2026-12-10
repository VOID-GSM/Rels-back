package com.example.rels.domain.lecture.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

final class SchoolTime {

	private static final ZoneId SCHOOL_ZONE = ZoneId.of("Asia/Seoul");

	private SchoolTime() {
	}

	static LocalDateTime now() {
		return LocalDateTime.now(SCHOOL_ZONE);
	}

	/** 학교 시각(한국 시간)을 실제 시점으로 바꾼다. 토큰 만료 시각처럼 시간대와 무관한 값에 쓴다. */
	static Instant toInstant(LocalDateTime schoolTime) {
		return schoolTime.atZone(SCHOOL_ZONE).toInstant();
	}

	static LocalDateTime fromServerTime(LocalDateTime serverTime) {
		return serverTime.atOffset(ZoneOffset.UTC).atZoneSameInstant(SCHOOL_ZONE).toLocalDateTime();
	}
}
