package com.fooddelivery.common.audit;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminAuditService {

    private final AdminAuditLogRepository auditLogRepository;

    /**
     * Records an append-only audit log inside the caller's active mutation transaction
     * so action and audit log always commit or roll back atomically.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AdminAuditLog record(UUID actorUserId, String action, String targetType, UUID targetId, String reason) {
        String cleanReason = (reason == null || reason.isBlank()) ? null : truncate(reason.trim(), 300);
        AdminAuditLog entry = new AdminAuditLog(actorUserId, action, targetType, targetId, cleanReason);
        return auditLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public Page<AdminAuditLog> listLogs(String action, String targetType, Pageable pageable) {
        String cleanAction = (action == null || action.isBlank()) ? null : action.trim().toUpperCase();
        String cleanTargetType = (targetType == null || targetType.isBlank()) ? null : targetType.trim().toUpperCase();
        return auditLogRepository.findFiltered(cleanAction, cleanTargetType, pageable);
    }

    private static String truncate(String s, int maxLen) {
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
