package com.example.rels.domain.lecture.dto.response;

import java.time.LocalDateTime;

/**
 * 릴스 라이브 상태.
 * availableFrom(강연 시작 10분 전)부터 켤 수 있고, endsAt(강연 종료 시각)에 자동으로 꺼진다.
 * endingSoon은 자동 종료 10분 전부터 true라 화면에 종료 안내를 띄우는 데 쓴다.
 */
public record LiveStatusResponse(
		boolean live,
		String mode,
		LocalDateTime startedAt,
		LocalDateTime availableFrom,
		LocalDateTime endsAt,
		boolean endingSoon
) {
}
