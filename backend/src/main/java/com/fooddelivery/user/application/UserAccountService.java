package com.fooddelivery.user.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class UserAccountService implements UserAccountPort {

    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<UserSummary> findById(UUID userId) {
        return userRepository.findById(userId)
                .map(u -> new UserSummary(
                        u.getId(),
                        u.getEmail(),
                        u.getFullName(),
                        u.getRole().name(),
                        u.getStatus().name()
                ));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserNotificationContact> findNotificationContact(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        return userRepository.findById(userId)
                .filter(u -> u.getDeletedAt() == null)
                .map(u -> new UserNotificationContact(
                        u.getId(),
                        extractFirstName(u.getFullName()),
                        u.getEmail(),
                        u.getPhone()
                ));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> findFirstNamesByIds(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> result = new HashMap<>();
        for (User user : userRepository.findAllById(userIds)) {
            result.put(user.getId(), extractFirstName(user.getFullName()));
        }
        return result;
    }

    private static String extractFirstName(String fullName) {
        if (fullName == null) {
            return "Customer";
        }
        String trimmed = fullName.trim();
        if (trimmed.isEmpty()) {
            return "Customer";
        }
        int spaceIdx = trimmed.indexOf(' ');
        return spaceIdx > 0 ? trimmed.substring(0, spaceIdx) : trimmed;
    }

    @Override
    @Transactional
    public void promoteToRestaurantOwner(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Owner user not found"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot promote non-active user");
        }
        if (user.getRole() == User.UserRole.RESTAURANT_OWNER) {
            return;
        }
        if (user.getRole() != User.UserRole.CUSTOMER) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "User role cannot be promoted to restaurant owner");
        }
        user.setRole(User.UserRole.RESTAURANT_OWNER);
        userRepository.save(user);
    }

    @Override
    @Transactional
    public void promoteToDriver(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Driver user not found"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot promote non-active user");
        }
        if (user.getRole() == User.UserRole.DRIVER) {
            return;
        }
        if (user.getRole() != User.UserRole.CUSTOMER) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "User role cannot be promoted to driver");
        }
        user.setRole(User.UserRole.DRIVER);
        userRepository.save(user);
    }
}
