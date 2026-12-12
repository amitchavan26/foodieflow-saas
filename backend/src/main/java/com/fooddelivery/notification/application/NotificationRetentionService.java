package com.fooddelivery.notification.application;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.notification.infrastructure.NotificationOutboxRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationRetentionService {

    private final NotificationOutboxRepository outboxRepository;
    private final NotificationProperties properties;

    @Transactional
    public int purgeExpired() {
        return purgeExpiredAsOf(Instant.now());
    }

    @Transactional
    public int purgeExpiredAsOf(Instant referenceTime) {
        int retentionDays = Math.max(1, properties.getRetentionDays());
        int maxInAppDays = Math.max(retentionDays, properties.getMaxInAppAgeDays());

        Instant readInAppCutoff = referenceTime.minus(retentionDays, ChronoUnit.DAYS);
        Instant allInAppCutoff = referenceTime.minus(maxInAppDays, ChronoUnit.DAYS);
        Instant sentExternalCutoff = referenceTime.minus(retentionDays, ChronoUnit.DAYS);

        int deleted = outboxRepository.deleteReadInAppBefore(readInAppCutoff);
        deleted += outboxRepository.deleteAllInAppBefore(allInAppCutoff);
        deleted += outboxRepository.deleteSentExternalBefore(sentExternalCutoff);

        if (deleted > 0) {
            log.info("Purged {} expired notification_outbox rows", deleted);
        }
        return deleted;
    }
}
