package com.fooddelivery.notification.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.fooddelivery.notification.domain.NotificationChannel;
import com.fooddelivery.notification.domain.NotificationOutbox;

@Repository
public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, UUID> {

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            INSERT INTO notification_outbox
                (id, event_id, recipient_user_id, channel, type, title, body, status, attempts, next_attempt_at, last_error, read_at, created_at, sent_at)
            VALUES
                (:id, :eventId, :recipientUserId, :channel, :type, :title, :body, :status, 0, :nextAttemptAt, :lastError, NULL, :createdAt, :sentAt)
            ON CONFLICT (event_id, channel, recipient_user_id) DO NOTHING
            """, nativeQuery = true)
    int insertIdempotent(
            @Param("id") UUID id,
            @Param("eventId") String eventId,
            @Param("recipientUserId") UUID recipientUserId,
            @Param("channel") String channel,
            @Param("type") String type,
            @Param("title") String title,
            @Param("body") String body,
            @Param("status") String status,
            @Param("nextAttemptAt") Instant nextAttemptAt,
            @Param("lastError") String lastError,
            @Param("createdAt") Instant createdAt,
            @Param("sentAt") Instant sentAt
    );

    Page<NotificationOutbox> findByRecipientUserIdAndChannelOrderByCreatedAtDesc(
            UUID recipientUserId,
            NotificationChannel channel,
            Pageable pageable
    );

    Page<NotificationOutbox> findByRecipientUserIdAndChannelAndReadAtIsNullOrderByCreatedAtDesc(
            UUID recipientUserId,
            NotificationChannel channel,
            Pageable pageable
    );

    long countByRecipientUserIdAndChannelAndReadAtIsNull(UUID recipientUserId, NotificationChannel channel);

    Optional<NotificationOutbox> findByIdAndRecipientUserIdAndChannel(
            UUID id,
            UUID recipientUserId,
            NotificationChannel channel
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE NotificationOutbox n
            SET n.readAt = :now
            WHERE n.id = :id
              AND n.recipientUserId = :recipientUserId
              AND n.channel = com.fooddelivery.notification.domain.NotificationChannel.IN_APP
              AND n.readAt IS NULL
            """)
    int markReadIfUnread(
            @Param("id") UUID id,
            @Param("recipientUserId") UUID recipientUserId,
            @Param("now") Instant now
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE NotificationOutbox n
            SET n.readAt = :now
            WHERE n.recipientUserId = :recipientUserId
              AND n.channel = com.fooddelivery.notification.domain.NotificationChannel.IN_APP
              AND n.readAt IS NULL
            """)
    int markAllRead(@Param("recipientUserId") UUID recipientUserId, @Param("now") Instant now);

    @Query(value = """
            SELECT * FROM notification_outbox
            WHERE channel IN ('EMAIL', 'SMS')
              AND status IN ('PENDING', 'FAILED')
              AND attempts < :maxAttempts
              AND next_attempt_at <= :now
            ORDER BY next_attempt_at ASC, created_at ASC
            FOR UPDATE SKIP LOCKED
            LIMIT :limit
            """, nativeQuery = true)
    List<NotificationOutbox> lockDueExternalBatch(@Param("now") Instant now, @Param("maxAttempts") int maxAttempts, @Param("limit") int limit);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            DELETE FROM NotificationOutbox n
            WHERE n.channel = com.fooddelivery.notification.domain.NotificationChannel.IN_APP
              AND n.readAt IS NOT NULL
              AND n.readAt < :cutoff
            """)
    int deleteReadInAppBefore(@Param("cutoff") Instant cutoff);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            DELETE FROM NotificationOutbox n
            WHERE n.channel = com.fooddelivery.notification.domain.NotificationChannel.IN_APP
              AND n.createdAt < :cutoff
            """)
    int deleteAllInAppBefore(@Param("cutoff") Instant cutoff);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            DELETE FROM NotificationOutbox n
            WHERE n.channel IN (
                com.fooddelivery.notification.domain.NotificationChannel.EMAIL,
                com.fooddelivery.notification.domain.NotificationChannel.SMS
            )
              AND n.status = com.fooddelivery.notification.domain.NotificationOutboxStatus.SENT
              AND n.sentAt IS NOT NULL
              AND n.sentAt < :cutoff
            """)
    int deleteSentExternalBefore(@Param("cutoff") Instant cutoff);
}
