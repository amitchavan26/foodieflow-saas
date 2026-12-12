package com.fooddelivery.admin.api;

import java.time.Instant;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fooddelivery.admin.api.dto.AdminAuditLogResponse;
import com.fooddelivery.admin.api.dto.AdminMetricsResponse;
import com.fooddelivery.admin.application.AdminMetricsService;
import com.fooddelivery.common.audit.AdminAuditService;
import com.fooddelivery.common.persistence.AdminQueryUtils;
import com.fooddelivery.order.api.dto.PageResponse;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminOperationsController {

    private static final Set<String> AUDIT_ALLOWED_SORTS = Set.of("createdAt", "action", "targetType");

    private final AdminMetricsService adminMetricsService;
    private final AdminAuditService adminAuditService;

    @GetMapping("/metrics")
    public AdminMetricsResponse getMetrics(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to
    ) {
        return adminMetricsService.getMetrics(from, to);
    }

    @GetMapping("/audit-logs")
    public PageResponse<AdminAuditLogResponse> listAuditLogs(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String targetType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort
    ) {
        Pageable pageable = AdminQueryUtils.toPageable(page, size, sort, AUDIT_ALLOWED_SORTS, "createdAt");
        Page<AdminAuditLogResponse> result = adminAuditService.listLogs(action, targetType, pageable)
                .map(AdminAuditLogResponse::fromEntity);
        return PageResponse.from(result);
    }
}
