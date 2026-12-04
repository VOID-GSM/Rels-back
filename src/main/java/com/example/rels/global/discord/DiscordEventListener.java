package com.example.rels.global.discord;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * DB 저장(커밋)이 끝난 뒤에만 봇으로 보낸다. 롤백되면 알림도 나가지 않는다.
 * 별도 스레드(@Async)에서 보내서 봇이 느리거나 꺼져 있어도 원래 요청은 기다리지 않는다.
 */
@Component
public class DiscordEventListener {

	private final DiscordBotClient botClient;

	public DiscordEventListener(DiscordBotClient botClient) {
		this.botClient = botClient;
	}

	@Async
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void onDiscordEvent(DiscordEvent event) {
		botClient.send(event);
	}
}
