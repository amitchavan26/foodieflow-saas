package com.fooddelivery.notification.application;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.notification.api.dto.NotificationResponse;
import com.fooddelivery.notification.domain.NotificationChannel;
import com.fooddelivery.notification.domain.NotificationOutbox;
import com.fooddelivery.notification.infrastructure.NotificationOutboxRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class NotificationQueryService {

    private static final int MAX_PAGE_SIZE = 50;

    private final NotificationOutboxRepository outboxRepository;

    @Transactional(readOnly = true)
    public Page<NotificationResponse> listMyInApp(UUID userId, boolean unreadOnly, int page, int size) {
        if (page < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page index must be >= 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page size must be between 1 and " + MAX_PAGE_SIZE);
        }
        Pageable pageable = PageRequest.of(page, size);
        Page<NotificationOutbox> rows = unreadOnly
                ? outboxRepository.findByRecipientUserIdAndChannelAndReadAtIsNullOrderByCreatedAtDesc(
                        userId, NotificationChannel.IN_APP, pageable)
                : outboxRepository.findByRecipientUserIdAndChannelOrderByCreatedAtDesc(
                        userId, NotificationChannel.IN_APP, pageable);
        return rows.map(NotificationResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public long countUnread(UUID userId) {
        return outboxRepository.countByRecipientUserIdAndChannelAndReadAtIsNull(userId, NotificationChannel.IN_APP);
    }

    @Transactional
    public NotificationResponse markRead(UUID userId, UUID notificationId) {
        NotificationOutbox existing = outboxRepository
                .findByIdAndRecipientUserIdAndChannel(notificationId, userId, NotificationChannel.IN_APP)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Notification not found"));

        if (existing.getReadAt() == null) {
            Instant now = Instant.now();
            outboxRepository.markReadIfUnread(notificationId, userId, now);
            existing.setReadAt(now);
        }
        return NotificationResponse.fromEntity(existing);
    }

    @Transactional
    public int markAllRead(UUID userId) {
        return outboxRepository.markAllRead(userId, Instant.now());
    }
}
