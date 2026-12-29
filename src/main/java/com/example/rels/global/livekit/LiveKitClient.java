package com.example.rels.global.livekit;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.SecretKey;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.WeakKeyException;

/**
 * 라이브 미디어 서버(LiveKit)와 통신한다. LiveKit Cloud든 직접 설치한 서버든 주소와 키만 바꾸면 된다.
 * 입장 토큰은 LiveKit 규격의 JWT(HS256)를 직접 만든다. 영상은 브라우저와 LiveKit이 직접 주고받고 백엔드는 거치지 않는다.
 */
@Component
public class LiveKitClient {

	private static final Logger log = LoggerFactory.getLogger(LiveKitClient.class);

	private final String url;
	private final String apiUrl;
	private final String apiKey;
	private final SecretKey secretKey;
	private final RestClient restClient;

	public LiveKitClient(@Value("${rels.live.url:}") String url,
						 @Value("${rels.live.api-url:}") String apiUrl,
						 @Value("${rels.live.api-key:}") String apiKey,
						 @Value("${rels.live.api-secret:}") String apiSecret) {
		// 끝에 /가 붙어 있으면 //twirp/...가 되어 방 닫기가 실패하므로 지운다.
		this.url = stripTrailingSlash(url);
		// 서버끼리 부르는 주소. 비우면 브라우저용 주소(wss://)를 https://로 바꿔 쓴다.
		this.apiUrl = !apiUrl.isBlank() ? stripTrailingSlash(apiUrl) : this.url.replaceFirst("^ws", "http");
		this.apiKey = apiKey;
		this.secretKey = toSecretKey(apiSecret);
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Duration.ofSeconds(3));
		requestFactory.setReadTimeout(Duration.ofSeconds(5));
		this.restClient = RestClient.builder().requestFactory(requestFactory).build();
	}

	public boolean isConfigured() {
		return !url.isBlank() && !apiKey.isBlank() && secretKey != null;
	}

	/** 브라우저가 접속할 LiveKit 주소(wss://...). */
	public String getUrl() {
		return url;
	}

	/**
	 * 방 입장 토큰. 연사는 송출 권한, 나머지는 시청만 한다.
	 * 이모티콘 반응은 LiveKit 데이터 메시지로 주고받아서 모두에게 데이터 송신(canPublishData)을 열어 둔다.
	 * 데이터 메시지는 화면·소리 송출과 별개라 시청자가 영상을 내보낼 수는 없다.
	 */
	public String createJoinToken(String room, String identity, String name, boolean canPublish, Instant expiresAt) {
		Map<String, Object> video = new LinkedHashMap<>();
		video.put("room", room);
		video.put("roomJoin", true);
		video.put("canPublish", canPublish);
		video.put("canSubscribe", true);
		video.put("canPublishData", true);
		return sign(identity, name, video, expiresAt);
	}

	/** 방을 닫아 남아 있는 사람을 모두 내보낸다. 실패해도 라이브 종료는 그대로 두고 기록만 남긴다. */
	public void closeRoom(String room) {
		if (!isConfigured()) {
			return;
		}
		Map<String, Object> video = Map.of("roomCreate", true);
		String adminToken = sign("rels-backend", null, video, Instant.now().plusSeconds(60));
		try {
			restClient.post()
					.uri(apiUrl + "/twirp/livekit.RoomService/DeleteRoom")
					.contentType(MediaType.APPLICATION_JSON)
					.headers(headers -> headers.setBearerAuth(adminToken))
					.body(Map.of("room", room))
					.retrieve()
					.toBodilessEntity();
		} catch (RestClientException e) {
			// 아무도 없어 방이 이미 사라진 경우도 여기로 온다.
			log.info("LiveKit 방 닫기 실패(이미 닫혔을 수 있음): room={}, reason={}", room, e.getMessage());
		}
	}

	private static String stripTrailingSlash(String value) {
		return value.trim().replaceAll("/+$", "");
	}

	/** 시크릿이 너무 짧으면 서버 전체가 뜨지 못하지 않도록, 라이브만 꺼진 것으로 두고 기록을 남긴다. */
	private static SecretKey toSecretKey(String apiSecret) {
		if (apiSecret.isBlank()) {
			return null;
		}
		try {
			return Keys.hmacShaKeyFor(apiSecret.getBytes(StandardCharsets.UTF_8));
		} catch (WeakKeyException e) {
			log.error("LIVEKIT_API_SECRET이 너무 짧습니다(32바이트 이상 필요). 라이브를 사용할 수 없습니다.");
			return null;
		}
	}

	private String sign(String identity, String name, Map<String, Object> video, Instant expiresAt) {
		Instant now = Instant.now();
		var builder = Jwts.builder()
				.issuer(apiKey)
				.subject(identity)
				.notBefore(Date.from(now))
				.expiration(Date.from(expiresAt))
				.claim("video", video);
		if (name != null) {
			builder.claim("name", name);
		}
		// LiveKit은 HS256만 받는다. 키 길이에 따라 다른 알고리즘이 골라지지 않게 고정한다.
		return builder.signWith(secretKey, Jwts.SIG.HS256).compact();
	}
}
