package com.fooddelivery.user.application;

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
}
