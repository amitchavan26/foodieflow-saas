package com.fooddelivery.notification.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.notification.domain.NotificationChannel;
import com.fooddelivery.notification.domain.NotificationOutboxStatus;
import com.fooddelivery.notification.infrastructure.NotificationOutboxRepository;
import com.fooddelivery.user.application.UserAccountPort;
import com.fooddelivery.user.application.UserAccountPort.UserNotificationContact;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class NotificationOutboxService {

    private final NotificationOutboxRepository outboxRepository;
    private final NotificationProperties properties;
    private final UserAccountPort userAccountPort;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void enqueue(String eventId, UUID recipientUserId, String type, String rawTitle, String rawBody) {
        if (eventId == null || eventId.isBlank() || recipientUserId == null || type == null || type.isBlank()) {
            return;
        }
        Optional<UserNotificationContact> contactOpt = userAccountPort.findNotificationContact(recipientUserId);
        if (contactOpt.isEmpty()) {
            return;
        }
        UserNotificationContact contact = contactOpt.get();

        String cleanEventId = truncate(eventId.trim(), 120);
        String cleanType = truncate(type.trim(), 60);
        String cleanTitle = sanitizePlainText(rawTitle, 200);
        String cleanBody = sanitizePlainText(rawBody, 1000);
        Instant now = Instant.now();

        outboxRepository.insertIdempotent(
                UUID.randomUUID(),
                cleanEventId,
                recipientUserId,
                NotificationChannel.IN_APP.name(),
                cleanType,
                cleanTitle,
                cleanBody,
                NotificationOutboxStatus.SENT.name(),
                now,
                null,
                now,
                now
        );

        if (properties.isEmailEnabledFor(cleanType)) {
            boolean hasEmail = contact.email() != null && !contact.email().isBlank();
            outboxRepository.insertIdempotent(
                    UUID.randomUUID(),
                    cleanEventId,
                    recipientUserId,
                    NotificationChannel.EMAIL.name(),
                    cleanType,
                    cleanTitle,
                    cleanBody,
                    hasEmail ? NotificationOutboxStatus.PENDING.name() : NotificationOutboxStatus.SKIPPED.name(),
                    now,
                    hasEmail ? null : "Missing recipient email",
                    now,
                    null
            );
        }

        if (properties.isSmsEnabledFor(cleanType)) {
            boolean hasPhone = contact.phone() != null && !contact.phone().isBlank();
            outboxRepository.insertIdempotent(
                    UUID.randomUUID(),
                    cleanEventId,
                    recipientUserId,
                    NotificationChannel.SMS.name(),
                    cleanType,
                    cleanTitle,
                    cleanBody,
                    hasPhone ? NotificationOutboxStatus.PENDING.name() : NotificationOutboxStatus.SKIPPED.name(),
                    now,
                    hasPhone ? null : "Missing recipient phone",
                    now,
                    null
            );
        }
    }

    public static String sanitizePlainText(String raw, int maxLen) {
        if (raw == null) {
            return "";
        }
        String singleLine = raw.replace('\r', ' ').replace('\n', ' ').trim();
        return truncate(singleLine, maxLen);
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) {
            return "";
        }
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
