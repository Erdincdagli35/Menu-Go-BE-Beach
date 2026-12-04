package com.edsoft.ed.soft.order;

import java.time.Instant;
import java.util.List;

public final class NotificationDtos {
    private NotificationDtos() {}

    public record NotificationResponse(Long id, String eventType, Long orderId, Long locationId,
                                       String preparationStation, String status, String summary,
                                       Instant createdAt, Instant readAt) {}

    public record NotificationInboxResponse(List<NotificationResponse> content, long unreadCount) {}
}
