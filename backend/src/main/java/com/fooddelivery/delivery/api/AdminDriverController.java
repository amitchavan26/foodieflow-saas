package com.fooddelivery.delivery.api;

import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.common.persistence.AdminQueryUtils;
import com.fooddelivery.common.security.CurrentUserService;
import com.fooddelivery.delivery.api.dto.AdminDriverReasonRequest;
import com.fooddelivery.delivery.api.dto.AdminDriverResponse;
import com.fooddelivery.delivery.application.AdminDriverService;
import com.fooddelivery.delivery.domain.DeliveryPartnerStatus;
import com.fooddelivery.order.api.dto.PageResponse;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Validated
@RestController
@RequestMapping("/api/v1/admin/drivers")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminDriverController {

    private static final Set<String> ALLOWED_SORTS = Set.of("createdAt", "status", "availableSince");

    private final AdminDriverService adminDriverService;
    private final CurrentUserService currentUserService;

    @GetMapping
    public PageResponse<AdminDriverResponse> listDrivers(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort
    ) {
        DeliveryPartnerStatus parsedStatus = parseStatus(status);
        Pageable pageable = AdminQueryUtils.toPageable(page, size, sort, ALLOWED_SORTS, "createdAt");
        Page<AdminDriverResponse> result = adminDriverService.listDrivers(parsedStatus, pageable);
        return PageResponse.from(result);
    }

    @PostMapping("/{id}/approve")
    public AdminDriverResponse approve(@PathVariable UUID id) {
        return adminDriverService.approve(id, currentUserService.getCurrentUserId());
    }

    @PostMapping("/{id}/suspend")
    public AdminDriverResponse suspend(
            @PathVariable UUID id,
            @Valid @RequestBody AdminDriverReasonRequest request
    ) {
        return adminDriverService.suspend(id, currentUserService.getCurrentUserId(), request.reason());
    }

    @PostMapping("/{id}/reinstate")
    public AdminDriverResponse reinstate(@PathVariable UUID id) {
        return adminDriverService.reinstate(id, currentUserService.getCurrentUserId());
    }

    private static DeliveryPartnerStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return DeliveryPartnerStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid driver status: " + status);
        }
    }
}
