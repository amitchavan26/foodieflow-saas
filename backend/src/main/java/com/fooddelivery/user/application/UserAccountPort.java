package com.fooddelivery.user.application;

import java.util.Optional;
import java.util.UUID;

public interface UserAccountPort {

    Optional<UserSummary> findById(UUID userId);

    void promoteToRestaurantOwner(UUID userId);

    record UserSummary(UUID id, String email, String fullName, String role, String status) {
    }
}
