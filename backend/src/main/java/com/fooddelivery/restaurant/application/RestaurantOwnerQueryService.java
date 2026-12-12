package com.fooddelivery.restaurant.application;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RestaurantOwnerQueryService implements RestaurantOwnerQuery {

    private final RestaurantRepository restaurantRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<RestaurantOwnerInfo> findRestaurantOwner(UUID restaurantId) {
        if (restaurantId == null) {
            return Optional.empty();
        }
        return restaurantRepository.findById(restaurantId)
                .filter(r -> r.getDeletedAt() == null)
                .map(r -> new RestaurantOwnerInfo(r.getId(), r.getOwnerUserId(), r.getName()));
    }
}
