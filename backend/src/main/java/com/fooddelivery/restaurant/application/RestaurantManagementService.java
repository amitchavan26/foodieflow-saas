package com.fooddelivery.restaurant.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.restaurant.api.dto.CategoryRequest;
import com.fooddelivery.restaurant.api.dto.MenuCategoryResponse;
import com.fooddelivery.restaurant.api.dto.MenuItemRequest;
import com.fooddelivery.restaurant.api.dto.MenuItemResponse;
import com.fooddelivery.restaurant.api.dto.OpeningHourDto;
import com.fooddelivery.restaurant.api.dto.OwnerRestaurantResponse;
import com.fooddelivery.restaurant.api.dto.PublicRestaurantDetailResponse;
import com.fooddelivery.restaurant.api.dto.UpdateCategoryRequest;
import com.fooddelivery.restaurant.api.dto.UpdateMenuItemRequest;
import com.fooddelivery.restaurant.api.dto.UpdateRestaurantRequest;
import com.fooddelivery.restaurant.domain.MenuCategory;
import com.fooddelivery.restaurant.domain.MenuItem;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.MenuCategoryRepository;
import com.fooddelivery.restaurant.infrastructure.MenuItemRepository;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RestaurantManagementService {

    private final RestaurantAccessService accessService;
    private final RestaurantRepository restaurantRepository;
    private final MenuCategoryRepository menuCategoryRepository;
    private final MenuItemRepository menuItemRepository;
    private final OpeningHoursService openingHoursService;

    @Value("${app.menu.max-item-price-cents:500000}")
    private long maxItemPriceCents = 500_000L;

    @Transactional(readOnly = true)
    public PublicRestaurantDetailResponse getPublicRestaurant(UUID restaurantId) {
        Restaurant restaurant = restaurantRepository
                .findByIdAndStatusAndPausedFalseAndDeletedAtIsNull(restaurantId, RestaurantStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Restaurant not found"));
        List<OpeningHourDto> hours = openingHoursService.listForRestaurant(restaurantId);
        List<MenuCategoryResponse> categories = menuCategoryRepository
                .findByRestaurantIdOrderBySortOrderAscCreatedAtAsc(restaurantId).stream()
                .map(MenuCategoryResponse::fromEntity)
                .toList();
        List<MenuItemResponse> items = menuItemRepository
                .findByRestaurantIdAndAvailableTrueAndDeletedAtIsNullOrderByCreatedAtAsc(restaurantId).stream()
                .map(MenuItemResponse::fromEntity)
                .toList();
        return PublicRestaurantDetailResponse.from(restaurant, hours, categories, items);
    }

    @Transactional(readOnly = true)
    public List<MenuItemResponse> getPublicMenuItems(UUID restaurantId) {
        restaurantRepository
                .findByIdAndStatusAndPausedFalseAndDeletedAtIsNull(restaurantId, RestaurantStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Restaurant not found"));
        return menuItemRepository
                .findByRestaurantIdAndAvailableTrueAndDeletedAtIsNullOrderByCreatedAtAsc(restaurantId).stream()
                .map(MenuItemResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public OwnerRestaurantResponse getMyRestaurant() {
        Restaurant restaurant = accessService.requireMyOwnedRestaurant();
        return OwnerRestaurantResponse.fromEntity(
                restaurant,
                openingHoursService.listForRestaurant(restaurant.getId())
        );
    }

    @Transactional
    public OwnerRestaurantResponse updateRestaurant(UUID restaurantId, UpdateRestaurantRequest request) {
        Restaurant restaurant = accessService.requireOwnedRestaurant(restaurantId);

        if (request.name() != null) {
            restaurant.setName(requireNonBlank(request.name(), "name"));
        }
        if (request.description() != null) {
            String trimmed = request.description().trim();
            restaurant.setDescription(trimmed.isEmpty() ? null : trimmed);
        }
        if (request.cuisine() != null) {
            restaurant.setCuisine(requireNonBlank(request.cuisine(), "cuisine"));
        }
        if (request.phone() != null) {
            restaurant.setPhone(requireNonBlank(request.phone(), "phone"));
        }
        if (request.addressLine() != null) {
            restaurant.setAddressLine(requireNonBlank(request.addressLine(), "addressLine"));
        }
        if (request.latitude() != null || request.longitude() != null) {
            if (request.latitude() == null || request.longitude() == null) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Both latitude and longitude must be provided together"
                );
            }
            restaurant.updateCoordinates(request.latitude(), request.longitude());
        }
        if (request.prepTimeMinutes() != null) {
            restaurant.setPrepTimeMinutes(request.prepTimeMinutes());
        }
        if (request.deliveryRadiusMeters() != null) {
            restaurant.setDeliveryRadiusMeters(request.deliveryRadiusMeters());
        }

        Restaurant saved = restaurantRepository.save(restaurant);
        List<OpeningHourDto> hours = request.openingHours() != null
                ? openingHoursService.replaceForRestaurant(saved.getId(), request.openingHours())
                : openingHoursService.listForRestaurant(saved.getId());
        return OwnerRestaurantResponse.fromEntity(saved, hours);
    }

    @Transactional
    public OwnerRestaurantResponse setPaused(UUID restaurantId, boolean paused) {
        Restaurant restaurant = accessService.requireOwnedRestaurant(restaurantId);
        if (restaurant.getStatus() == RestaurantStatus.SUSPENDED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Suspended restaurant cannot be modified by owner"
            );
        }
        restaurant.setPaused(paused);
        Restaurant saved = restaurantRepository.save(restaurant);
        return OwnerRestaurantResponse.fromEntity(
                saved,
                openingHoursService.listForRestaurant(saved.getId())
        );
    }

    @Transactional(readOnly = true)
    public List<MenuCategoryResponse> listCategories(UUID restaurantId) {
        accessService.requireOwnedRestaurant(restaurantId);
        return menuCategoryRepository.findByRestaurantIdOrderBySortOrderAscCreatedAtAsc(restaurantId).stream()
                .map(MenuCategoryResponse::fromEntity)
                .toList();
    }

    @Transactional
    public MenuCategoryResponse createCategory(UUID restaurantId, CategoryRequest request) {
        accessService.requireOwnedRestaurant(restaurantId);
        MenuCategory category = new MenuCategory(restaurantId, request.name().trim(), request.sortOrder());
        return MenuCategoryResponse.fromEntity(menuCategoryRepository.save(category));
    }

    @Transactional
    public MenuCategoryResponse updateCategory(UUID restaurantId, UUID categoryId, UpdateCategoryRequest request) {
        MenuCategory category = accessService.requireOwnedCategory(restaurantId, categoryId);
        String nextName = request.name() != null
                ? requireNonBlank(request.name(), "name")
                : category.getName();
        int nextSort = request.sortOrder() != null ? request.sortOrder() : category.getSortOrder();
        category.update(nextName, nextSort);
        return MenuCategoryResponse.fromEntity(menuCategoryRepository.save(category));
    }

    @Transactional
    public void deleteCategory(UUID restaurantId, UUID categoryId) {
        accessService.requireOwnedCategory(restaurantId, categoryId);
        menuItemRepository.clearCategoryForRestaurant(restaurantId, categoryId);
        menuCategoryRepository.deleteById(categoryId);
    }

    @Transactional(readOnly = true)
    public List<MenuItemResponse> listOwnerMenuItems(UUID restaurantId) {
        accessService.requireOwnedRestaurant(restaurantId);
        return menuItemRepository.findByRestaurantIdAndDeletedAtIsNullOrderByCreatedAtAsc(restaurantId).stream()
                .map(MenuItemResponse::fromEntity)
                .toList();
    }

    @Transactional
    public MenuItemResponse createMenuItem(UUID restaurantId, MenuItemRequest request) {
        accessService.requireOwnedRestaurant(restaurantId);
        validateItemPrice(request.priceInCents());
        if (request.categoryId() != null) {
            accessService.requireOwnedCategory(restaurantId, request.categoryId());
        }
        String description = request.description() == null ? null : request.description().trim();
        boolean available = request.isAvailable() == null || request.isAvailable();
        MenuItem item = new MenuItem(
                restaurantId,
                request.categoryId(),
                request.name().trim(),
                (description == null || description.isEmpty()) ? null : description,
                request.priceInCents(),
                available
        );
        return MenuItemResponse.fromEntity(menuItemRepository.save(item));
    }

    @Transactional
    public MenuItemResponse updateMenuItem(UUID restaurantId, UUID itemId, UpdateMenuItemRequest request) {
        MenuItem item = accessService.requireOwnedMenuItem(restaurantId, itemId);
        if (request.name() != null) {
            item.setName(requireNonBlank(request.name(), "name"));
        }
        if (request.description() != null) {
            String trimmed = request.description().trim();
            item.setDescription(trimmed.isEmpty() ? null : trimmed);
        }
        if (request.priceInCents() != null) {
            validateItemPrice(request.priceInCents());
            item.setPriceInCents(request.priceInCents());
        }
        if (Boolean.TRUE.equals(request.clearCategory())) {
            item.setCategoryId(null);
        } else if (request.categoryId() != null) {
            accessService.requireOwnedCategory(restaurantId, request.categoryId());
            item.setCategoryId(request.categoryId());
        }
        if (request.isAvailable() != null) {
            item.setAvailable(request.isAvailable());
        }
        return MenuItemResponse.fromEntity(menuItemRepository.save(item));
    }

    @Transactional
    public void deleteMenuItem(UUID restaurantId, UUID itemId) {
        MenuItem item = accessService.requireOwnedMenuItem(restaurantId, itemId);
        item.markDeleted(Instant.now());
        menuItemRepository.save(item);
    }

    private void validateItemPrice(long priceInCents) {
        if (priceInCents <= 0 || priceInCents > maxItemPriceCents) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "priceInCents must be between 1 and " + maxItemPriceCents
            );
        }
    }

    private static String requireNonBlank(String value, String fieldName) {
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " must not be blank");
        }
        return trimmed;
    }
}
