package com.fooddelivery.restaurant.api;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.fooddelivery.common.security.CurrentUserService;
import com.fooddelivery.restaurant.api.dto.OnboardRestaurantRequest;
import com.fooddelivery.restaurant.api.dto.OwnerRestaurantResponse;
import com.fooddelivery.restaurant.application.RestaurantOnboardingService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/restaurants/onboard")
@RequiredArgsConstructor
public class RestaurantOnboardingController {

    private final RestaurantOnboardingService onboardingService;
    private final CurrentUserService currentUserService;

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.CREATED)
    public OwnerRestaurantResponse onboard(@Valid @RequestBody OnboardRestaurantRequest request) {
        return onboardingService.apply(currentUserService.getCurrentUserId(), request);
    }

    @GetMapping("/status")
    @PreAuthorize("isAuthenticated()")
    public OwnerRestaurantResponse getMyStatus() {
        return onboardingService.getMyApplication(currentUserService.getCurrentUserId());
    }
}
