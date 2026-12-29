package com.example.rels.domain.lecture.dto.response;

import java.time.LocalDateTime;

/**
 * 사설 강연의 수락 대기 신청 한 건.
 * type은 SEAT(좌석) 또는 LIVE(라이브)다.
 */
public record PrivateLectureRequestResponse(
		Long userId,
		String name,
		String studentNumber,
		String type,
		LocalDateTime requestedAt
) {
}
