package com.example.rels.domain.notification.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 오래된 웹 알림을 매일 지워서 알림 테이블이 끝없이 커지지 않게 한다. 기본 90일 보관. */
@Component
public class NotificationCleanupScheduler {

	private static final Logger log = LoggerFactory.getLogger(NotificationCleanupScheduler.class);

	private final NotificationService notificationService;
	private final int retentionDays;

	public NotificationCleanupScheduler(NotificationService notificationService,
										@Value("${rels.notification.retention-days:90}") int retentionDays) {
		this.notificationService = notificationService;
		this.retentionDays = retentionDays;
	}

	@Scheduled(cron = "${rels.notification.cleanup-cron:0 30 4 * * *}")
	public void deleteOldNotifications() {
		int deletedCount = notificationService.deleteOlderThan(retentionDays);
		log.info("{}일 지난 웹 알림 {}건 삭제", retentionDays, deletedCount);
	}
}
