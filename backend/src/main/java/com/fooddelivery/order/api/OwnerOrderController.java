package com.fooddelivery.order.api;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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

import com.fooddelivery.order.api.dto.OwnerOrderResponse;
import com.fooddelivery.order.api.dto.PageResponse;
import com.fooddelivery.order.api.dto.RejectOrderRequest;
import com.fooddelivery.order.application.OrderService;
import com.fooddelivery.order.domain.OrderStatus;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

@Validated
@RestController
@RequestMapping("/api/v1/owner/restaurants/{restaurantId}/orders")
@PreAuthorize("hasRole('RESTAURANT_OWNER')")
@RequiredArgsConstructor
public class OwnerOrderController {

    private final OrderService orderService;

    @GetMapping
    public PageResponse<OwnerOrderResponse> listOrders(
            @PathVariable UUID restaurantId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        OrderStatus parsedStatus = parseStatusFilter(status);
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<OwnerOrderResponse> result = orderService.listOwnerOrders(restaurantId, parsedStatus, pageable);
        return PageResponse.from(result);
    }

    @PostMapping("/{orderId}/accept")
    public OwnerOrderResponse acceptOrder(
            @PathVariable UUID restaurantId,
            @PathVariable UUID orderId
    ) {
        return orderService.acceptOrder(restaurantId, orderId);
    }

    @PostMapping("/{orderId}/reject")
    public OwnerOrderResponse rejectOrder(
            @PathVariable UUID restaurantId,
            @PathVariable UUID orderId,
            @Valid @RequestBody RejectOrderRequest request
    ) {
        return orderService.rejectOrder(restaurantId, orderId, request.reason());
    }

    @PostMapping("/{orderId}/preparing")
    public OwnerOrderResponse markPreparing(
            @PathVariable UUID restaurantId,
            @PathVariable UUID orderId
    ) {
        return orderService.markPreparing(restaurantId, orderId);
    }

    @PostMapping("/{orderId}/ready")
    public OwnerOrderResponse markReady(
            @PathVariable UUID restaurantId,
            @PathVariable UUID orderId
    ) {
        return orderService.markReady(restaurantId, orderId);
    }

    private static OrderStatus parseStatusFilter(String status) {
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
