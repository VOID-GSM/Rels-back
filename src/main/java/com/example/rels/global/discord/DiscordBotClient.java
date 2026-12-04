package com.example.rels.global.discord;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 디스코드 봇의 /events로 알림을 보낸다.
 * 봇 주소(rels.discord.bot-url)가 비어 있으면 아무것도 하지 않는다. 실패해도 예외를 밖으로 던지지 않는다.
 */
@Component
public class DiscordBotClient {

	private static final Logger log = LoggerFactory.getLogger(DiscordBotClient.class);

	private final RestClient restClient;
	private final boolean enabled;

	public DiscordBotClient(RestClient.Builder builder,
							@Value("${rels.discord.bot-url:}") String botUrl,
							@Value("${rels.discord.bot-token:}") String botToken) {
		this.enabled = botUrl != null && !botUrl.isBlank();

		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(3_000);
		requestFactory.setReadTimeout(5_000);

		this.restClient = builder
				.baseUrl(enabled ? botUrl : "http://localhost")
				.requestFactory(requestFactory)
				.defaultHeader("X-Bot-Token", botToken)
				.build();
	}

	public boolean isEnabled() {
		return enabled;
	}

	public void send(DiscordEvent event) {
		if (!enabled) {
			return;
		}
		try {
			restClient.post()
					.uri("/events")
					.contentType(MediaType.APPLICATION_JSON)
					.body(event)
					.retrieve()
					.toBodilessEntity();
		} catch (Exception e) {
			log.warn("디스코드 봇 알림 전송 실패: type={}, message={}", event.type(), e.getMessage());
		}
	}
}
