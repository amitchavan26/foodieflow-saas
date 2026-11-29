package com.fooddelivery.order.api;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.fooddelivery.common.security.CurrentUserService;
import com.fooddelivery.order.api.dto.CreateOrderRequest;
import com.fooddelivery.order.api.dto.CreateOrderResponse;
import com.fooddelivery.order.api.dto.OrderResponse;
import com.fooddelivery.order.application.OrderService;
import com.fooddelivery.order.application.OrderTrackingService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final OrderTrackingService trackingService;
    private final CurrentUserService currentUserService;

    @PostMapping("/restaurants/{restaurantId}/orders")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateOrderResponse createOrder(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody CreateOrderRequest request
    ) {
        return orderService.createOrder(restaurantId, currentUserService.getCurrentUserId(), request);
    }

    @GetMapping("/orders/my-orders")
    @PreAuthorize("isAuthenticated()")
    public List<OrderResponse> myOrders() {
        return orderService.listMyOrders(currentUserService.getCurrentUserId());
    }

    @GetMapping("/orders/{orderId}")
    @PreAuthorize("isAuthenticated()")
    public OrderResponse getOrder(@PathVariable UUID orderId) {
        return orderService.getMyOrder(orderId, currentUserService.getCurrentUserId());
    }

    @GetMapping(value = "/orders/{orderId}/track", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("isAuthenticated()")
    public SseEmitter trackOrder(@PathVariable UUID orderId) {
        return trackingService.subscribe(orderId, currentUserService.getCurrentUserId());
    }
}
