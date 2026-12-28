package com.example.rels.global.livekit;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

class LiveKitClientTest {

	private static final String SECRET = "test-livekit-secret-test-livekit-secret-test-livekit-secret";

	@Test
	@DisplayName("LiveKit 규격대로 HS256 토큰에 방과 권한을 담는다.")
	void createJoinToken() {
		LiveKitClient client = new LiveKitClient("wss://live.example.com", "", "api-key", SECRET);

		String token = client.createJoinToken("lecture-10", "2", "1101 학생", false, Instant.now().plusSeconds(600));

		Jws<Claims> parsed = Jwts.parser()
				.verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
				.build()
				.parseSignedClaims(token);
		assertEquals("HS256", parsed.getHeader().getAlgorithm());
		Claims claims = parsed.getPayload();
		assertEquals("api-key", claims.getIssuer());
		assertEquals("2", claims.getSubject());
		assertEquals("1101 학생", claims.get("name", String.class));
		Map<?, ?> video = claims.get("video", Map.class);
		assertEquals("lecture-10", video.get("room"));
		assertEquals(true, video.get("roomJoin"));
		assertEquals(false, video.get("canPublish"));
		assertEquals(true, video.get("canSubscribe"));
		// 이모티콘 반응(데이터 메시지)은 시청자도 보낼 수 있다.
		assertEquals(true, video.get("canPublishData"));
	}

	@Test
	@DisplayName("키가 비어 있으면 설정 안 됨으로 본다.")
	void notConfiguredWithoutKeys() {
		assertFalse(new LiveKitClient("", "", "", "").isConfigured());
		assertTrue(new LiveKitClient("wss://live.example.com", "", "api-key", SECRET).isConfigured());
	}

	@Test
	@DisplayName("주소 끝의 /는 지운다.")
	void stripsTrailingSlash() {
		assertEquals("wss://live.example.com", new LiveKitClient("wss://live.example.com/", "", "api-key", SECRET).getUrl());
	}

	@Test
	@DisplayName("시크릿이 32바이트보다 짧으면 서버를 멈추지 않고 설정 안 됨으로 본다.")
	void shortSecretIsNotConfigured() {
		assertFalse(new LiveKitClient("wss://live.example.com", "", "api-key", "too-short").isConfigured());
	}
}
