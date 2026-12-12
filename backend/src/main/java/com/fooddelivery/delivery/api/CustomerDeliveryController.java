package com.fooddelivery.delivery.api;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fooddelivery.common.security.CurrentUserService;
import com.fooddelivery.delivery.api.dto.CustomerDeliveryResponse;
import com.fooddelivery.delivery.application.DriverService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class CustomerDeliveryController {

    private final DriverService driverService;
    private final CurrentUserService currentUserService;

    @GetMapping("/{orderId}/delivery")
    @PreAuthorize("hasRole('CUSTOMER')")
    public CustomerDeliveryResponse getOrderDelivery(@PathVariable UUID orderId) {
        return driverService.getCustomerDeliveryInfo(orderId, currentUserService.getCurrentUserId());
    }
}
