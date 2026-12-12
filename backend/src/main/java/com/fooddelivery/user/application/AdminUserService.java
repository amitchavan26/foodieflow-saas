package com.fooddelivery.user.application;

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
import com.fooddelivery.common.event.UserSuspendedEvent;
import com.fooddelivery.common.persistence.AdminQueryUtils;
import com.fooddelivery.user.api.dto.AdminUserResponse;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;
import com.fooddelivery.user.infrastructure.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final UserRepository userRepository;
    private final AdminAuditService auditService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public Page<AdminUserResponse> listUsers(User.UserRole role, UserStatus status, String q, Pageable pageable) {
        String searchPattern = AdminQueryUtils.toEscapedSearchPattern(q);
        return userRepository.findForAdmin(role, status, searchPattern, pageable)
                .map(AdminUserResponse::fromEntity);
    }

    @Transactional
    public AdminUserResponse suspendUser(UUID targetUserId, UUID actorUserId, String reason) {
        User target = findActiveRowOr404(targetUserId);
        enforceNotSelfOrAdmin(target, actorUserId);

        if (target.getStatus() == UserStatus.SUSPENDED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "User is already suspended");
        }
        target.setStatus(UserStatus.SUSPENDED);
        User saved = userRepository.save(target);
        auditService.record(actorUserId, "USER_SUSPEND", "USER", targetUserId, reason);
        eventPublisher.publishEvent(new UserSuspendedEvent(saved.getId(), reason, Instant.now()));
        return AdminUserResponse.fromEntity(saved);
    }

    @Transactional
    public AdminUserResponse activateUser(UUID targetUserId, UUID actorUserId, String reason) {
        User target = findActiveRowOr404(targetUserId);
        enforceNotSelfOrAdmin(target, actorUserId);

        if (target.getStatus() == UserStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "User is already active");
        }
        target.setStatus(UserStatus.ACTIVE);
        User saved = userRepository.save(target);
        auditService.record(actorUserId, "USER_ACTIVATE", "USER", targetUserId, reason);
        return AdminUserResponse.fromEntity(saved);
    }

    private User findActiveRowOr404(UUID userId) {
        return userRepository.findById(userId)
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private void enforceNotSelfOrAdmin(User target, UUID actorUserId) {
        if (target.getId().equals(actorUserId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Admins cannot suspend or activate their own account");
        }
        if (target.getRole() == User.UserRole.ADMIN) {
            long activeAdmins = userRepository.countByRoleAndStatusAndDeletedAtIsNull(
                    User.UserRole.ADMIN,
                    UserStatus.ACTIVE
            );
            if (activeAdmins <= 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot modify the last active admin account");
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot suspend or activate another admin account");
        }
    }
}
