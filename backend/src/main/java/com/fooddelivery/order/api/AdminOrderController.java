package com.fooddelivery.order.api;

import java.time.Instant;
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
import com.fooddelivery.order.api.dto.AdminOrderReasonRequest;
import com.fooddelivery.order.api.dto.AdminOrderResponse;
import com.fooddelivery.order.api.dto.PageResponse;
import com.fooddelivery.order.application.OrderService;
import com.fooddelivery.order.domain.OrderStatus;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Validated
@RestController
@RequestMapping("/api/v1/admin/orders")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminOrderController {

    private static final Set<String> ALLOWED_SORTS = Set.of("createdAt", "status", "totalAmountInCents");

    private final OrderService orderService;
    private final CurrentUserService currentUserService;

    @GetMapping
    public PageResponse<AdminOrderResponse> listOrders(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID restaurantId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort
    ) {
        OrderStatus parsedStatus = parseStatus(status);
        Pageable pageable = AdminQueryUtils.toPageable(page, size, sort, ALLOWED_SORTS, "createdAt");
        Page<AdminOrderResponse> result = orderService.listAdminOrders(parsedStatus, restaurantId, from, to, pageable);
        return PageResponse.from(result);
    }

    @GetMapping("/{id}")
    public AdminOrderResponse getOrder(@PathVariable UUID id) {
        return orderService.getAdminOrder(id);
    }

    @PostMapping("/{id}/force-cancel")
    public AdminOrderResponse forceCancel(
            @PathVariable UUID id,
            @Valid @RequestBody AdminOrderReasonRequest request
    ) {
        return orderService.adminForceCancel(id, currentUserService.getCurrentUserId(), request.reason());
    }

    @PostMapping("/{id}/release-driver")
    public AdminOrderResponse releaseDriver(
            @PathVariable UUID id,
            @Valid @RequestBody AdminOrderReasonRequest request
    ) {
        return orderService.adminReleaseDriver(id, currentUserService.getCurrentUserId(), request.reason());
    }

    private static OrderStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return OrderStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order status: " + status);
        }
    }
}
