package com.fooddelivery.restaurant.application;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.fooddelivery.restaurant.infrastructure.MenuItemRepository;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class MenuCatalogQueryService implements MenuCatalogQuery {

    private final RestaurantRepository restaurantRepository;
    private final MenuItemRepository menuItemRepository;

    @Override
    public Optional<OrderableRestaurant> findOrderableRestaurant(UUID restaurantId) {
        return restaurantRepository.findById(restaurantId)
                .map(restaurant -> new OrderableRestaurant(
                        restaurant.getId(),
                        restaurant.getOwnerUserId(),
                        restaurant.getStatus(),
                        restaurant.isPaused(),
                        restaurant.getDeletedAt() != null
                ));
    }

    @Override
    public List<CatalogItem> findItems(UUID restaurantId, Collection<UUID> menuItemIds) {
        if (menuItemIds == null || menuItemIds.isEmpty()) {
            return List.of();
        }
        return menuItemRepository.findByRestaurantIdAndIdIn(restaurantId, menuItemIds).stream()
                .map(item -> new CatalogItem(
                        item.getId(),
                        item.getRestaurantId(),
                        item.getName(),
                        item.getPriceInCents(),
                        item.isAvailable(),
                        item.getDeletedAt()
                ))
                .toList();
    }
}

