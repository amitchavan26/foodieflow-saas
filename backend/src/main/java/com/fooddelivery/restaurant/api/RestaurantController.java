package com.fooddelivery.restaurant.api;

import com.fooddelivery.common.persistence.AdminQueryUtils;
import com.fooddelivery.restaurant.api.dto.PublicRestaurantDetailResponse;
import com.fooddelivery.restaurant.api.dto.RestaurantResponse;
import com.fooddelivery.restaurant.application.RestaurantManagementService;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/restaurants")
@RequiredArgsConstructor
public class RestaurantController {

    private final RestaurantRepository restaurantRepository;
    private final RestaurantManagementService managementService;

    // Validation constants
    private static final double MIN_LAT = -90.0;
    private static final double MAX_LAT = 90.0;
    private static final double MIN_LNG = -180.0;
    private static final double MAX_LNG = 180.0;
    private static final double MAX_RADIUS_METERS = 50_000.0; // 50km max

    @GetMapping
    public List<RestaurantResponse> getRestaurants(
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lng,
            @RequestParam(defaultValue = "5000") Double radiusMeters,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String cuisine
    ) {
        if ((lat == null) != (lng == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Both lat and lng must be provided together");
        }
        if (lat != null && lng != null) {
            validateCoordinates(lat, lng, radiusMeters);
        }

        String searchPattern = AdminQueryUtils.toEscapedSearchPattern(q);
        String searchParam = searchPattern == null ? "" : searchPattern;
        String cuisineParam = (cuisine == null || cuisine.isBlank())
                ? ""
                : cuisine.trim().toLowerCase(Locale.ROOT);

        List<RestaurantRepository.RestaurantSearchRow> rows = (lat != null && lng != null)
                ? restaurantRepository.findNearbyFiltered(lat, lng, radiusMeters, searchParam, cuisineParam)
                : restaurantRepository.findAllActiveFiltered(searchParam, cuisineParam);

        return rows.stream()
                .map(RestaurantResponse::fromSearchRow)
                .toList();
    }

    @GetMapping("/{restaurantId}")
    public PublicRestaurantDetailResponse getRestaurant(@PathVariable UUID restaurantId) {
        return managementService.getPublicRestaurant(restaurantId);
    }

    private void validateCoordinates(double lat, double lng, double radiusMeters) {
        if (lat < MIN_LAT || lat > MAX_LAT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Invalid latitude: must be between " + MIN_LAT + " and " + MAX_LAT);
        }
        if (lng < MIN_LNG || lng > MAX_LNG) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Invalid longitude: must be between " + MIN_LNG + " and " + MAX_LNG);
        }
        if (radiusMeters <= 0 || radiusMeters > MAX_RADIUS_METERS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Invalid radius: must be between 1 and " + MAX_RADIUS_METERS + " meters");
        }
    }
}
