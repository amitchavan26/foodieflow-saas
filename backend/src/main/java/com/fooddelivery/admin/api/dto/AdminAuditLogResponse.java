package com.fooddelivery.admin.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.fooddelivery.common.audit.AdminAuditLog;

public record AdminAuditLogResponse(
        UUID id,
        UUID actorUserId,
        String action,
        String targetType,
        UUID targetId,
        String reason,
        Instant createdAt
) {
    public static AdminAuditLogResponse fromEntity(AdminAuditLog entry) {
        return new AdminAuditLogResponse(
                entry.getId(),
                entry.getActorUserId(),
                entry.getAction(),
                entry.getTargetType(),
                entry.getTargetId(),
                entry.getReason(),
                entry.getCreatedAt()
        );
    }
}
