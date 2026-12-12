package com.fooddelivery.restaurant.api;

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
import com.fooddelivery.order.api.dto.PageResponse;
import com.fooddelivery.restaurant.api.dto.AdminRestaurantReasonRequest;
import com.fooddelivery.restaurant.api.dto.AdminRestaurantResponse;
import com.fooddelivery.restaurant.application.AdminRestaurantService;
import com.fooddelivery.restaurant.domain.RestaurantStatus;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Validated
@RestController
@RequestMapping("/api/v1/admin/restaurants")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminRestaurantController {

    private static final Set<String> ALLOWED_SORTS = Set.of("createdAt", "name", "status");

    private final AdminRestaurantService adminRestaurantService;
    private final CurrentUserService currentUserService;

    @GetMapping
    public PageResponse<AdminRestaurantResponse> listRestaurants(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort
    ) {
        RestaurantStatus parsedStatus = parseStatus(status);
        Pageable pageable = AdminQueryUtils.toPageable(page, size, sort, ALLOWED_SORTS, "createdAt");
        Page<AdminRestaurantResponse> result = adminRestaurantService.listRestaurants(parsedStatus, q, pageable);
        return PageResponse.from(result);
    }

    @PostMapping("/{id}/approve")
    public AdminRestaurantResponse approve(@PathVariable UUID id) {
        return adminRestaurantService.approve(id, currentUserService.getCurrentUserId());
    }

    @PostMapping("/{id}/reject")
    public AdminRestaurantResponse reject(
            @PathVariable UUID id,
            @Valid @RequestBody AdminRestaurantReasonRequest request
    ) {
        return adminRestaurantService.reject(id, currentUserService.getCurrentUserId(), request.reason());
    }

    @PostMapping("/{id}/suspend")
    public AdminRestaurantResponse suspend(
            @PathVariable UUID id,
            @Valid @RequestBody AdminRestaurantReasonRequest request
    ) {
        return adminRestaurantService.suspend(id, currentUserService.getCurrentUserId(), request.reason());
    }

    @PostMapping("/{id}/reinstate")
    public AdminRestaurantResponse reinstate(@PathVariable UUID id) {
        return adminRestaurantService.reinstate(id, currentUserService.getCurrentUserId());
    }

    private static RestaurantStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return RestaurantStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid restaurant status: " + status);
        }
    }
}
