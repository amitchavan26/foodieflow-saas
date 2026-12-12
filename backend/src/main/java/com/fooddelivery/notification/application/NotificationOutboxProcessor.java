package com.fooddelivery.notification.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.fooddelivery.notification.domain.NotificationChannel;
import com.fooddelivery.notification.domain.NotificationOutbox;
import com.fooddelivery.notification.domain.NotificationOutboxStatus;
import com.fooddelivery.notification.infrastructure.NotificationOutboxRepository;
import com.fooddelivery.user.application.UserAccountPort;
import com.fooddelivery.user.application.UserAccountPort.UserNotificationContact;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationOutboxProcessor {

    private final NotificationOutboxRepository outboxRepository;
    private final NotificationProperties properties;
    private final UserAccountPort userAccountPort;
    private final EmailSender emailSender;
    private final SmsSender smsSender;
    private final PlatformTransactionManager transactionManager;

    public int processDueOutbox() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Integer processed = tx.execute(status -> processBatchInTx());
        return processed == null ? 0 : processed;
    }

    private int processBatchInTx() {
        Instant now = Instant.now();
        int batchLimit = Math.max(1, properties.getBatchSize());
        int maxAttempts = Math.max(1, properties.getMaxAttempts());
        List<NotificationOutbox> due = outboxRepository.lockDueExternalBatch(now, maxAttempts, batchLimit);
        if (due.isEmpty()) {
            return 0;
        }

        int handled = 0;
        for (NotificationOutbox item : due) {
            Optional<UserNotificationContact> contactOpt = userAccountPort.findNotificationContact(item.getRecipientUserId());
            if (item.getChannel() == NotificationChannel.EMAIL) {
                String email = contactOpt.map(UserNotificationContact::email).orElse(null);
                if (email == null || email.isBlank()) {
                    markSkipped(item, "Missing recipient email");
                    handled++;
                    continue;
                }
                dispatchExternal(item, () -> emailSender.send(item.getId(), item.getType(), email, item.getTitle(), item.getBody()));
                handled++;
            } else if (item.getChannel() == NotificationChannel.SMS) {
                String phone = contactOpt.map(UserNotificationContact::phone).orElse(null);
                if (phone == null || phone.isBlank()) {
                    markSkipped(item, "Missing recipient phone");
                    handled++;
                    continue;
                }
                dispatchExternal(item, () -> smsSender.send(item.getId(), item.getType(), phone, item.getTitle(), item.getBody()));
                handled++;
            }
        }
        return handled;
    }

    private void dispatchExternal(NotificationOutbox item, Runnable sendCall) {
        int nextAttempt = item.getAttempts() + 1;
        item.setAttempts(nextAttempt);
        Instant now = Instant.now();
        try {
            sendCall.run();
            item.setStatus(NotificationOutboxStatus.SENT);
            item.setSentAt(now);
            item.setLastError(null);
        } catch (Exception ex) {
            item.setStatus(NotificationOutboxStatus.FAILED);
            long baseSec = Math.max(1L, properties.getBaseBackoffSeconds());
            long backoffSec = Math.min(3600L, baseSec * (1L << Math.min(10, nextAttempt - 1)));
            item.setNextAttemptAt(now.plusSeconds(backoffSec));
            item.setLastError(sanitizeError(ex));
            log.warn("Notification send failed id={} channel={} attempt={}/{}: {}",
                    item.getId(), item.getChannel(), nextAttempt, properties.getMaxAttempts(), item.getLastError());
        }
        outboxRepository.save(item);
    }

    private void markSkipped(NotificationOutbox item, String reason) {
        item.setStatus(NotificationOutboxStatus.SKIPPED);
        item.setLastError(reason);
        outboxRepository.save(item);
    }

    private static String sanitizeError(Exception ex) {
        String prefix = ex.getClass().getSimpleName();
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) {
            return prefix;
        }
        // Strip email-like tokens and long digit strings so no PII reaches last_error
        String scrubbed = msg.replaceAll("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}", "[redacted-email]")
                .replaceAll("\\d{6,}", "[redacted-num]");
        String combined = prefix + ": " + scrubbed.trim();
        return combined.length() <= 500 ? combined : combined.substring(0, 500);
    }
}
