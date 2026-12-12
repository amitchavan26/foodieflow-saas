package com.fooddelivery.notification.application;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class NotificationScheduler {

    private final NotificationOutboxProcessor outboxProcessor;
    private final NotificationRetentionService retentionService;

    @Scheduled(fixedDelayString = "${app.notifications.process-delay-ms:30000}")
    public void runOutboxProcessor() {
        try {
            outboxProcessor.processDueOutbox();
        } catch (Exception ex) {
            log.warn("Notification outbox processor cycle failed: {}", ex.getClass().getSimpleName());
        }
    }

    @Scheduled(cron = "${app.notifications.purge-cron:0 0 3 * * *}")
    public void runRetentionPurge() {
        try {
            retentionService.purgeExpired();
        } catch (Exception ex) {
            log.warn("Notification retention purge failed: {}", ex.getClass().getSimpleName());
        }
    }
}
