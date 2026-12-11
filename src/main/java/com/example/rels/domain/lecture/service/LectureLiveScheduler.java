package com.example.rels.domain.lecture.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 종료 시각이 지났거나, 일정이 바뀌었거나, 승인이 취소된 릴스 라이브를 자동으로 끈다. */
@Component
public class LectureLiveScheduler {

	private static final Logger log = LoggerFactory.getLogger(LectureLiveScheduler.class);

	private final LectureLiveService lectureLiveService;

	public LectureLiveScheduler(LectureLiveService lectureLiveService) {
		this.lectureLiveService = lectureLiveService;
	}

	@Scheduled(fixedDelayString = "${rels.live.auto-end-delay-ms:30000}")
	public void endExpiredLives() {
		int ended = lectureLiveService.endExpiredLives();
		if (ended > 0) {
			log.info("켜져 있으면 안 되는 라이브 {}개를 껐습니다.", ended);
		}
	}
}
