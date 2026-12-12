package com.fooddelivery.restaurant.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.fooddelivery.restaurant.domain.MenuItem;

@Repository
public interface MenuItemRepository extends JpaRepository<MenuItem, UUID> {
    List<MenuItem> findByRestaurantId(UUID restaurantId);

    List<MenuItem> findByRestaurantIdAndDeletedAtIsNullOrderByCreatedAtAsc(UUID restaurantId);

    List<MenuItem> findByRestaurantIdAndAvailableTrueAndDeletedAtIsNullOrderByCreatedAtAsc(UUID restaurantId);

    List<MenuItem> findByRestaurantIdAndIdIn(UUID restaurantId, Collection<UUID> ids);

    Optional<MenuItem> findByIdAndRestaurantIdAndDeletedAtIsNull(UUID id, UUID restaurantId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE MenuItem m SET m.categoryId = null WHERE m.restaurantId = :restaurantId AND m.categoryId = :categoryId")
    int clearCategoryForRestaurant(@Param("restaurantId") UUID restaurantId, @Param("categoryId") UUID categoryId);
}
