package com.fooddelivery.restaurant.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.fooddelivery.restaurant.domain.MenuItem;

@Repository
public interface MenuItemRepository extends JpaRepository<MenuItem, UUID> {
    List<MenuItem> findByRestaurantId(UUID restaurantId);

    List<MenuItem> findByRestaurantIdAndDeletedAtIsNullOrderByCreatedAtAsc(UUID restaurantId);

    List<MenuItem> findByRestaurantIdAndAvailableTrueAndDeletedAtIsNullOrderByCreatedAtAsc(UUID restaurantId);

    List<MenuItem> findByRestaurantIdAndIdIn(UUID restaurantId, Collection<UUID> ids);

    Optional<MenuItem> findByIdAndRestaurantIdAndDeletedAtIsNull(UUID id, UUID restaurantId);

    List<MenuItem> findByRestaurantIdAndCategoryId(UUID restaurantId, UUID categoryId);
}
