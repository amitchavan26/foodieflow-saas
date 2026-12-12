package com.fooddelivery.restaurant.api;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fooddelivery.restaurant.api.dto.MenuItemResponse;
import com.fooddelivery.restaurant.application.RestaurantManagementService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/restaurants")
@RequiredArgsConstructor
public class MenuItemController {

    private final RestaurantManagementService managementService;

    @GetMapping("/{restaurantId}/menu-items")
    public List<MenuItemResponse> getMenuItems(@PathVariable UUID restaurantId) {
        return managementService.getPublicMenuItems(restaurantId);
    }
}