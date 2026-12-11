package com.example.rels.domain.lecture.dto.response;

import java.time.LocalDateTime;

/** LiveKit 접속 정보. 프론트는 url과 token으로 방에 들어간다. canPublish가 true면 연사(송출)다. */
public record LiveTokenResponse(
		String url,
		String token,
		String room,
		boolean canPublish,
		LocalDateTime expiresAt
) {
}
