package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/notifications")
public class OrderNotificationController {
    private final OrderNotificationService notifications;

    public OrderNotificationController(OrderNotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    public NotificationDtos.NotificationInboxResponse list(
            @RequestParam(defaultValue = "30") int limit,
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            Authentication authentication) {
        return new NotificationDtos.NotificationInboxResponse(
                notifications.list(limit, unreadOnly, authentication),
                notifications.unreadCount(authentication));
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@PathVariable Long id, Authentication authentication) {
        notifications.markRead(id, authentication);
    }
}
