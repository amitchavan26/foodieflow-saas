package com.fooddelivery.restaurant.application;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.common.event.RestaurantApprovedEvent;

import com.fooddelivery.restaurant.api.dto.OnboardRestaurantRequest;
import com.fooddelivery.restaurant.api.dto.OpeningHourDto;
import com.fooddelivery.restaurant.api.dto.OwnerRestaurantResponse;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;
import com.fooddelivery.user.application.UserAccountPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RestaurantOnboardingService {

    private final RestaurantRepository restaurantRepository;
    private final OpeningHoursService openingHoursService;
    private final UserAccountPort userAccountPort;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public OwnerRestaurantResponse apply(UUID customerUserId, OnboardRestaurantRequest request) {
        if (restaurantRepository.existsByOwnerUserIdAndDeletedAtIsNullAndStatusNot(customerUserId, RestaurantStatus.REJECTED)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "You already have an existing restaurant application or storefront"
            );
        }

        Restaurant restaurant = new Restaurant();
        restaurant.setOwnerUserId(customerUserId);
        restaurant.setName(request.name().trim());
        restaurant.setSlug(generateUniqueSlug(request.name()));
        restaurant.setDescription(trimToNull(request.description()));
        restaurant.setCuisine(request.cuisine().trim());
        restaurant.setPhone(request.phone().trim());
        restaurant.setAddressLine(request.addressLine().trim());
        restaurant.updateCoordinates(request.latitude(), request.longitude());
        restaurant.setStatus(RestaurantStatus.PENDING_APPROVAL);
        restaurant.setPaused(false);
        restaurant.setPrepTimeMinutes(request.prepTimeMinutes());
        restaurant.setDeliveryRadiusMeters(request.deliveryRadiusMeters());

        Restaurant saved;
        try {
            saved = restaurantRepository.saveAndFlush(restaurant);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "You already have an existing restaurant application or storefront"
            );
        }

        List<OpeningHourDto> hours = request.openingHours() == null
                ? List.of()
                : openingHoursService.replaceForRestaurant(saved.getId(), request.openingHours());

        return OwnerRestaurantResponse.fromEntity(saved, hours);
    }

    @Transactional(readOnly = true)
    public OwnerRestaurantResponse getMyApplication(UUID userId) {
        Restaurant restaurant = restaurantRepository.findFirstByOwnerUserIdAndDeletedAtIsNullOrderByCreatedAtDesc(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No restaurant application found"));
        List<OpeningHourDto> hours = openingHoursService.listForRestaurant(restaurant.getId());
        return OwnerRestaurantResponse.fromEntity(restaurant, hours);
    }

    /**
     * Approves a pending restaurant application and promotes its owner to RESTAURANT_OWNER.
     * Invoked by platform admin workflows (Phase 5 exposes the HTTP endpoint).
     */
    @Transactional
    public OwnerRestaurantResponse approveRestaurant(UUID restaurantId) {
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .filter(r -> r.getDeletedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Restaurant not found"));
        if (restaurant.getStatus() != RestaurantStatus.PENDING_APPROVAL) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Restaurant is not pending approval (current status: " + restaurant.getStatus() + ")"
            );
        }
        restaurant.setStatus(RestaurantStatus.ACTIVE);
        Restaurant saved = restaurantRepository.save(restaurant);
        userAccountPort.promoteToRestaurantOwner(saved.getOwnerUserId());
        eventPublisher.publishEvent(new RestaurantApprovedEvent(
                saved.getId(), saved.getOwnerUserId(), saved.getName(), Instant.now()));
        List<OpeningHourDto> hours = openingHoursService.listForRestaurant(saved.getId());
        return OwnerRestaurantResponse.fromEntity(saved, hours);
    }

    private String generateUniqueSlug(String name) {
        String base = name.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (base.isEmpty()) {
            base = "restaurant";
        }
        if (base.length() > 100) {
            base = base.substring(0, 100);
        }
        String candidate = base;
        int attempt = 0;
        while (restaurantRepository.existsBySlug(candidate)) {
            attempt++;
            String suffix = "-" + UUID.randomUUID().toString().substring(0, 6);
            int maxBaseLen = Math.min(base.length(), 120 - suffix.length());
            candidate = base.substring(0, maxBaseLen) + suffix;
            if (attempt > 10) {
                candidate = "rest-" + UUID.randomUUID().toString().substring(0, 12);
                break;
            }
        }
        return candidate;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
