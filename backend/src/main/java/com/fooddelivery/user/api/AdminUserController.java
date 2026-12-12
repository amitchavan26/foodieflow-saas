package com.fooddelivery.user.api;

import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.common.persistence.AdminQueryUtils;
import com.fooddelivery.common.security.CurrentUserService;
import com.fooddelivery.order.api.dto.PageResponse;
import com.fooddelivery.user.api.dto.AdminUserReasonRequest;
import com.fooddelivery.user.api.dto.AdminUserResponse;
import com.fooddelivery.user.application.AdminUserService;
import com.fooddelivery.user.domain.User;
import com.fooddelivery.user.domain.UserStatus;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Validated
@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminUserController {

    private static final Set<String> ALLOWED_SORTS = Set.of("createdAt", "email", "fullName", "role", "status");

    private final AdminUserService adminUserService;
    private final CurrentUserService currentUserService;

    @GetMapping
    public PageResponse<AdminUserResponse> listUsers(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort
    ) {
        User.UserRole parsedRole = parseRole(role);
        UserStatus parsedStatus = parseStatus(status);
        Pageable pageable = AdminQueryUtils.toPageable(page, size, sort, ALLOWED_SORTS, "createdAt");
        Page<AdminUserResponse> result = adminUserService.listUsers(parsedRole, parsedStatus, q, pageable);
        return PageResponse.from(result);
    }

    @PostMapping("/{id}/suspend")
    public AdminUserResponse suspendUser(
            @PathVariable UUID id,
            @RequestBody(required = false) @Valid AdminUserReasonRequest request
    ) {
        String reason = request != null ? request.reason() : null;
        return adminUserService.suspendUser(id, currentUserService.getCurrentUserId(), reason);
    }

    @PostMapping("/{id}/activate")
    public AdminUserResponse activateUser(
            @PathVariable UUID id,
            @RequestBody(required = false) @Valid AdminUserReasonRequest request
    ) {
        String reason = request != null ? request.reason() : null;
        return adminUserService.activateUser(id, currentUserService.getCurrentUserId(), reason);
    }

    private static User.UserRole parseRole(String role) {
        if (role == null || role.isBlank()) {
            return null;
        }
        try {
            return User.UserRole.valueOf(role.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid user role: " + role);
        }
    }

    private static UserStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return UserStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid user status: " + status);
        }
    }
}
