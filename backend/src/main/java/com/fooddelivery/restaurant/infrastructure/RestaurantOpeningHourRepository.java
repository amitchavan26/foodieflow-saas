package com.fooddelivery.restaurant.infrastructure;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.fooddelivery.restaurant.domain.RestaurantOpeningHour;

@Repository
public interface RestaurantOpeningHourRepository extends JpaRepository<RestaurantOpeningHour, UUID> {

    List<RestaurantOpeningHour> findByRestaurantIdOrderByDayOfWeekAsc(UUID restaurantId);

    void deleteByRestaurantId(UUID restaurantId);
}
