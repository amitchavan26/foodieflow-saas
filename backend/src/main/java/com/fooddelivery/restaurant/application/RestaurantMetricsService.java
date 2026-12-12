package com.fooddelivery.restaurant.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RestaurantMetricsService implements RestaurantMetricsPort {

    private final RestaurantRepository restaurantRepository;

    @Override
    @Transactional(readOnly = true)
    public long countActiveRestaurants() {
        return restaurantRepository.countByStatusAndDeletedAtIsNull(RestaurantStatus.ACTIVE);
    }
}
