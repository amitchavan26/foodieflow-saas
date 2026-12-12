package com.fooddelivery.restaurant.application;

import java.time.Instant;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.common.audit.AdminAuditService;
import com.fooddelivery.common.event.RestaurantRejectedEvent;
import com.fooddelivery.common.event.RestaurantSuspendedEvent;
import com.fooddelivery.common.persistence.AdminQueryUtils;
import com.fooddelivery.restaurant.api.dto.AdminRestaurantResponse;
import com.fooddelivery.restaurant.domain.Restaurant;
import com.fooddelivery.restaurant.domain.RestaurantStatus;
import com.fooddelivery.restaurant.infrastructure.RestaurantRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminRestaurantService {

    private final RestaurantRepository restaurantRepository;
    private final RestaurantOnboardingService onboardingService;
    private final AdminAuditService auditService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public Page<AdminRestaurantResponse> listRestaurants(RestaurantStatus status, String q, Pageable pageable) {
        String searchPattern = AdminQueryUtils.toEscapedSearchPattern(q);
        return restaurantRepository.findForAdmin(status, searchPattern, pageable)
                .map(AdminRestaurantResponse::fromEntity);
    }

    @Transactional
    public AdminRestaurantResponse approve(UUID restaurantId, UUID actorUserId) {
        onboardingService.approveRestaurant(restaurantId);
        Restaurant updated = findActiveRowOr404(restaurantId);
        auditService.record(actorUserId, "RESTAURANT_APPROVE", "RESTAURANT", restaurantId, null);
        return AdminRestaurantResponse.fromEntity(updated);
    }

    @Transactional
    public AdminRestaurantResponse reject(UUID restaurantId, UUID actorUserId, String rawReason) {
        String reason = requireReason(rawReason);
        Restaurant restaurant = findActiveRowOr404(restaurantId);
        if (restaurant.getStatus() != RestaurantStatus.PENDING_APPROVAL) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Restaurant can only be rejected from PENDING_APPROVAL (current: " + restaurant.getStatus() + ")"
            );
        }
        restaurant.setStatus(RestaurantStatus.REJECTED);
        restaurant.setRejectionReason(reason);
        Restaurant saved = restaurantRepository.save(restaurant);
        auditService.record(actorUserId, "RESTAURANT_REJECT", "RESTAURANT", restaurantId, reason);
        eventPublisher.publishEvent(new RestaurantRejectedEvent(
                saved.getId(), saved.getOwnerUserId(), saved.getName(), reason, Instant.now()));
        return AdminRestaurantResponse.fromEntity(saved);
    }

    @Transactional
    public AdminRestaurantResponse suspend(UUID restaurantId, UUID actorUserId, String rawReason) {
        String reason = requireReason(rawReason);
        Restaurant restaurant = findActiveRowOr404(restaurantId);
        if (restaurant.getStatus() != RestaurantStatus.ACTIVE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only ACTIVE restaurants can be suspended (current: " + restaurant.getStatus() + ")"
            );
        }
        restaurant.setStatus(RestaurantStatus.SUSPENDED);
        restaurant.setSuspensionReason(reason);
        Restaurant saved = restaurantRepository.save(restaurant);
        auditService.record(actorUserId, "RESTAURANT_SUSPEND", "RESTAURANT", restaurantId, reason);
        eventPublisher.publishEvent(new RestaurantSuspendedEvent(
                saved.getId(), saved.getOwnerUserId(), saved.getName(), reason, Instant.now()));
        return AdminRestaurantResponse.fromEntity(saved);
    }

    @Transactional
    public AdminRestaurantResponse reinstate(UUID restaurantId, UUID actorUserId) {
        Restaurant restaurant = findActiveRowOr404(restaurantId);
        if (restaurant.getStatus() != RestaurantStatus.SUSPENDED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only SUSPENDED restaurants can be reinstated (current: " + restaurant.getStatus() + ")"
            );
        }
        restaurant.setStatus(RestaurantStatus.ACTIVE);
        restaurant.setSuspensionReason(null);
        Restaurant saved = restaurantRepository.save(restaurant);
        auditService.record(actorUserId, "RESTAURANT_REINSTATE", "RESTAURANT", restaurantId, null);
        return AdminRestaurantResponse.fromEntity(saved);
    }

    private Restaurant findActiveRowOr404(UUID restaurantId) {
        return restaurantRepository.findById(restaurantId)
                .filter(r -> r.getDeletedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Restaurant not found"));
    }

    private static String requireReason(String rawReason) {
        String trimmed = rawReason == null ? "" : rawReason.trim();
        if (trimmed.isEmpty() || trimmed.length() > 300) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reason must be between 1 and 300 characters");
        }
        return trimmed;
    }
}
