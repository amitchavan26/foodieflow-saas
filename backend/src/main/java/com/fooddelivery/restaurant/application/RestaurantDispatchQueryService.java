package com.fooddelivery.restaurant.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RestaurantDispatchQueryService implements RestaurantDispatchQuery {

    private final RestaurantRepository restaurantRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<RestaurantDispatchInfo> findRestaurantForDispatch(UUID restaurantId) {
        if (restaurantId == null) {
            return Optional.empty();
        }
        return restaurantRepository.findById(restaurantId)
                .filter(r -> r.getDeletedAt() == null && r.getStatus() == RestaurantStatus.ACTIVE)
                .map(RestaurantDispatchQueryService::toInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, RestaurantDispatchInfo> findRestaurantsByIds(Collection<UUID> restaurantIds) {
        if (restaurantIds == null || restaurantIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, RestaurantDispatchInfo> map = new HashMap<>();
        for (Restaurant r : restaurantRepository.findAllById(restaurantIds)) {
            map.put(r.getId(), toInfo(r));
        }
        return map;
    }

    private static RestaurantDispatchInfo toInfo(Restaurant r) {
        boolean hasLoc = r.getLocation() != null && r.getLatitude() != null && r.getLongitude() != null;
        double lat = r.getLatitude() != null ? r.getLatitude().doubleValue() : 0.0;
        double lng = r.getLongitude() != null ? r.getLongitude().doubleValue() : 0.0;
        return new RestaurantDispatchInfo(r.getId(), r.getName(), r.getAddressLine(), lat, lng, hasLoc);
    }
}
