package com.edsoft.ed.soft.order;

import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/admin/notifications")
public class OrderNotificationStreamController {
    private final OrderNotificationStreamService streams;

    public OrderNotificationStreamController(OrderNotificationStreamService streams) {
        this.streams = streams;
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new OrderException(org.springframework.http.HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return streams.subscribe();
    }
}
