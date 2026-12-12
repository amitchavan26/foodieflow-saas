package com.fooddelivery.common.audit;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Strictly append-only repository for {@link AdminAuditLog} (no update or delete methods).
 */
public interface AdminAuditLogRepository extends Repository<AdminAuditLog, UUID> {

    AdminAuditLog save(AdminAuditLog entry);

    @Query("""
            SELECT a FROM AdminAuditLog a
            WHERE (:action IS NULL OR a.action = :action)
              AND (:targetType IS NULL OR a.targetType = :targetType)
            ORDER BY a.createdAt DESC, a.id DESC
            """)
    Page<AdminAuditLog> findFiltered(
            @Param("action") String action,
            @Param("targetType") String targetType,
            Pageable pageable
    );
}
