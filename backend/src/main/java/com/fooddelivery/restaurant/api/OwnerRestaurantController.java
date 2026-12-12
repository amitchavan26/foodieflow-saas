package com.fooddelivery.restaurant.api;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.fooddelivery.restaurant.api.dto.CategoryRequest;
import com.fooddelivery.restaurant.api.dto.MenuCategoryResponse;
import com.fooddelivery.restaurant.api.dto.MenuItemRequest;
import com.fooddelivery.restaurant.api.dto.MenuItemResponse;
import com.fooddelivery.restaurant.api.dto.OwnerRestaurantResponse;
import com.fooddelivery.restaurant.api.dto.UpdateCategoryRequest;
import com.fooddelivery.restaurant.api.dto.UpdateMenuItemRequest;
import com.fooddelivery.restaurant.api.dto.UpdateRestaurantRequest;
import com.fooddelivery.restaurant.application.RestaurantManagementService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/owner/restaurants")
@PreAuthorize("hasRole('RESTAURANT_OWNER')")
@RequiredArgsConstructor
public class OwnerRestaurantController {

    private final RestaurantManagementService managementService;

    @GetMapping("/me")
    public OwnerRestaurantResponse getMyRestaurant() {
        return managementService.getMyRestaurant();
    }

    @PatchMapping("/{restaurantId}")
    public OwnerRestaurantResponse updateRestaurant(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody UpdateRestaurantRequest request
    ) {
        return managementService.updateRestaurant(restaurantId, request);
    }

    @PostMapping("/{restaurantId}/pause")
    public OwnerRestaurantResponse pauseRestaurant(@PathVariable UUID restaurantId) {
        return managementService.setPaused(restaurantId, true);
    }

    @PostMapping("/{restaurantId}/resume")
    public OwnerRestaurantResponse resumeRestaurant(@PathVariable UUID restaurantId) {
        return managementService.setPaused(restaurantId, false);
    }

    @GetMapping("/{restaurantId}/categories")
    public List<MenuCategoryResponse> listCategories(@PathVariable UUID restaurantId) {
        return managementService.listCategories(restaurantId);
    }

    @PostMapping("/{restaurantId}/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public MenuCategoryResponse createCategory(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody CategoryRequest request
    ) {
        return managementService.createCategory(restaurantId, request);
    }

    @PatchMapping("/{restaurantId}/categories/{categoryId}")
    public MenuCategoryResponse updateCategory(
            @PathVariable UUID restaurantId,
            @PathVariable UUID categoryId,
            @Valid @RequestBody UpdateCategoryRequest request
    ) {
        return managementService.updateCategory(restaurantId, categoryId, request);
    }

    @DeleteMapping("/{restaurantId}/categories/{categoryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCategory(
            @PathVariable UUID restaurantId,
            @PathVariable UUID categoryId
    ) {
        managementService.deleteCategory(restaurantId, categoryId);
    }

    @GetMapping("/{restaurantId}/menu-items")
    public List<MenuItemResponse> listMenuItems(@PathVariable UUID restaurantId) {
        return managementService.listOwnerMenuItems(restaurantId);
    }

    @PostMapping("/{restaurantId}/menu-items")
    @ResponseStatus(HttpStatus.CREATED)
    public MenuItemResponse createMenuItem(
            @PathVariable UUID restaurantId,
            @Valid @RequestBody MenuItemRequest request
    ) {
        return managementService.createMenuItem(restaurantId, request);
    }

    @PatchMapping("/{restaurantId}/menu-items/{itemId}")
    public MenuItemResponse updateMenuItem(
            @PathVariable UUID restaurantId,
            @PathVariable UUID itemId,
            @Valid @RequestBody UpdateMenuItemRequest request
    ) {
        return managementService.updateMenuItem(restaurantId, itemId, request);
    }

    @DeleteMapping("/{restaurantId}/menu-items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMenuItem(
            @PathVariable UUID restaurantId,
            @PathVariable UUID itemId
    ) {
        managementService.deleteMenuItem(restaurantId, itemId);
    }
}
