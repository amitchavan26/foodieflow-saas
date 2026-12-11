package com.fooddelivery.delivery.api;

import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fooddelivery.common.security.CurrentUserService;
import com.fooddelivery.delivery.api.dto.AvailabilityRequest;
import com.fooddelivery.delivery.api.dto.DriverOrderResponse;
import com.fooddelivery.delivery.api.dto.DriverProfileResponse;
import com.fooddelivery.delivery.api.dto.LocationUpdateRequest;
import com.fooddelivery.delivery.application.DriverService;
import com.fooddelivery.order.api.dto.PageResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

@Validated
@RestController
@RequestMapping("/api/v1/driver")
@PreAuthorize("hasRole('DRIVER')")
@RequiredArgsConstructor
public class DriverController {

    private final DriverService driverService;
    private final CurrentUserService currentUserService;

    @GetMapping("/profile")
    public DriverProfileResponse getProfile() {
        return driverService.getProfile(currentUserService.getCurrentUserId());
    }

    @PatchMapping("/availability")
    public DriverProfileResponse updateAvailability(@Valid @RequestBody AvailabilityRequest request) {
        return driverService.updateAvailability(currentUserService.getCurrentUserId(), request.online());
    }

    @PostMapping("/location")
    public DriverProfileResponse updateLocation(@Valid @RequestBody LocationUpdateRequest request) {
        return driverService.updateLocation(
                currentUserService.getCurrentUserId(),
                request.latitude(),
                request.longitude()
        );
    }

    @GetMapping("/orders")
    public PageResponse<DriverOrderResponse> listOrders(
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        Pageable pageable = PageRequest.of(page, size);
        return PageResponse.from(driverService.listDriverOrders(currentUserService.getCurrentUserId(), active, pageable));
    }

    @PostMapping("/orders/{orderId}/pickup")
    public DriverOrderResponse pickupOrder(@PathVariable UUID orderId) {
        return driverService.pickupOrder(currentUserService.getCurrentUserId(), orderId);
    }

    @PostMapping("/orders/{orderId}/deliver")
    public DriverOrderResponse deliverOrder(@PathVariable UUID orderId) {
        return driverService.deliverOrder(currentUserService.getCurrentUserId(), orderId);
    }
}
