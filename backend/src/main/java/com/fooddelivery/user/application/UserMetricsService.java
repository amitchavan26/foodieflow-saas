package com.fooddelivery.user.application;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.infrastructure.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class UserMetricsService implements UserMetricsPort {

    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public Map<String, Long> countUsersByRole() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (User.UserRole role : User.UserRole.values()) {
            counts.put(role.name(), 0L);
        }
        for (Object[] row : userRepository.countUsersByRole()) {
            User.UserRole role = (User.UserRole) row[0];
            Long count = (Long) row[1];
            counts.put(role.name(), count != null ? count : 0L);
        }
        return counts;
    }
}
