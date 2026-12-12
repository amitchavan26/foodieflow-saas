package com.fooddelivery.restaurant.application;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.common.security.CurrentUserService;
import com.fooddelivery.restaurant.domain.MenuCategory;
import com.fooddelivery.restaurant.domain.MenuItem;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.MenuCategoryRepository;
import com.fooddelivery.restaurant.infrastructure.MenuItemRepository;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;

import lombok.RequiredArgsConstructor;

/**
 * Enforces tenant ownership for restaurant owner endpoints, returning 404 for missing
 * or cross-tenant resources so existence of other tenants' IDs is never leaked.
 */
@Service
@RequiredArgsConstructor
public class RestaurantAccessService {

    private final CurrentUserService currentUserService;
    private final RestaurantRepository restaurantRepository;
    private final MenuCategoryRepository menuCategoryRepository;
    private final MenuItemRepository menuItemRepository;

    @Transactional(readOnly = true)
    public Restaurant requireMyOwnedRestaurant() {
        UUID userId = currentUserService.getCurrentUserId();
        return restaurantRepository.findByOwnerUserIdAndDeletedAtIsNullAndStatusNot(userId, RestaurantStatus.REJECTED)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Restaurant not found"));
    }

    @Transactional(readOnly = true)
    public Restaurant requireOwnedRestaurant(UUID restaurantId) {
        UUID userId = currentUserService.getCurrentUserId();
        return restaurantRepository.findByIdAndOwnerUserIdAndDeletedAtIsNullAndStatusNot(
                        restaurantId, userId, RestaurantStatus.REJECTED)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Restaurant not found"));
    }

    @Transactional(readOnly = true)
    public MenuCategory requireOwnedCategory(UUID restaurantId, UUID categoryId) {
        requireOwnedRestaurant(restaurantId);
        return menuCategoryRepository.findByIdAndRestaurantId(categoryId, restaurantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Menu category not found"));
    }

    @Transactional(readOnly = true)
    public MenuItem requireOwnedMenuItem(UUID restaurantId, UUID itemId) {
        requireOwnedRestaurant(restaurantId);
        return menuItemRepository.findByIdAndRestaurantIdAndDeletedAtIsNull(itemId, restaurantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Menu item not found"));
    }
}
