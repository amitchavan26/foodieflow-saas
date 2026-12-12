package com.fooddelivery.notification.api;

import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fooddelivery.common.security.CurrentUserService;
import com.fooddelivery.notification.api.dto.NotificationResponse;
import com.fooddelivery.notification.api.dto.UnreadCountResponse;
import com.fooddelivery.notification.application.NotificationQueryService;
import com.fooddelivery.order.api.dto.PageResponse;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/notifications")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationQueryService queryService;
    private final CurrentUserService currentUserService;

    @GetMapping
    public PageResponse<NotificationResponse> listMyNotifications(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Page<NotificationResponse> result = queryService.listMyInApp(
                currentUserService.getCurrentUserId(), unreadOnly, page, size);
        return PageResponse.from(result);
    }

    @GetMapping("/unread-count")
    public UnreadCountResponse unreadCount() {
        return new UnreadCountResponse(queryService.countUnread(currentUserService.getCurrentUserId()));
    }

    @PostMapping("/{id}/read")
    public NotificationResponse markRead(@PathVariable UUID id) {
        return queryService.markRead(currentUserService.getCurrentUserId(), id);
    }

    @PostMapping("/read-all")
    public Map<String, Integer> markAllRead() {
        int updated = queryService.markAllRead(currentUserService.getCurrentUserId());
        return Map.of("updated", updated);
    }
}
