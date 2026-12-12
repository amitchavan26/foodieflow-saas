package com.fooddelivery.order.api;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.fooddelivery.common.security.CurrentUserService;
import com.fooddelivery.order.api.dto.CancelOrderRequest;
import com.fooddelivery.order.api.dto.CreateOrderRequest;
import com.fooddelivery.order.api.dto.CreateOrderResponse;
import com.fooddelivery.order.api.dto.OrderResponse;
import com.fooddelivery.order.api.dto.PageResponse;
import com.fooddelivery.order.api.dto.VerifyPaymentRequest;
import com.fooddelivery.order.application.OrderService;
import com.fooddelivery.order.application.OrderTrackingService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final OrderTrackingService trackingService;
    private final CurrentUserService currentUserService;

    @PostMapping("/restaurants/{restaurantId}/orders")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateOrderResponse createOrder(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody CreateOrderRequest request
    ) {
        return orderService.createOrder(restaurantId, currentUserService.getCurrentUserId(), request);
    }

    @GetMapping("/orders/my-orders")
    @PreAuthorize("isAuthenticated()")
    public PageResponse<OrderResponse> myOrders(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<OrderResponse> orderPage = orderService.listMyOrders(currentUserService.getCurrentUserId(), pageable);
        return PageResponse.from(orderPage);
    }

    @GetMapping("/orders/{orderId}")
    @PreAuthorize("isAuthenticated()")
    public OrderResponse getOrder(@PathVariable UUID orderId) {
        return orderService.getMyOrder(orderId, currentUserService.getCurrentUserId());
    }

    @PostMapping("/orders/{orderId}/verify-payment")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderResponse verifyPayment(
            @PathVariable UUID orderId,
            @Valid @RequestBody VerifyPaymentRequest request
    ) {
        return orderService.verifyCustomerPayment(orderId, currentUserService.getCurrentUserId(), request);
    }

    @PostMapping("/orders/{orderId}/cancel")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderResponse cancelOrder(
            @PathVariable UUID orderId,
            @RequestBody(required = false) @Valid CancelOrderRequest request
    ) {
        String reason = request != null ? request.reason() : null;
        return orderService.cancelOrder(orderId, currentUserService.getCurrentUserId(), reason);
    }

    @GetMapping(value = "/orders/{orderId}/track", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("isAuthenticated()")
    public SseEmitter trackOrder(@PathVariable UUID orderId) {
        return trackingService.subscribe(orderId, currentUserService.getCurrentUserId());
    }
}