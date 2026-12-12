package com.fooddelivery.user.application;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface UserAccountPort {

    Optional<UserSummary> findById(UUID userId);

    Optional<UserNotificationContact> findNotificationContact(UUID userId);

    Map<UUID, String> findFirstNamesByIds(Collection<UUID> userIds);

    void promoteToRestaurantOwner(UUID userId);

    void promoteToDriver(UUID userId);

    record UserSummary(UUID id, String email, String fullName, String role, String status) {
    }

    record UserNotificationContact(UUID id, String firstName, String email, String phone) {
    }
}
