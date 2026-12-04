package com.edsoft.ed.soft.order;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
public class OrderPreparationController {
    private final OrderService orderService;

    public OrderPreparationController(OrderService orderService) {
        this.orderService = orderService;
    }

    /** ADMIN-only until authenticated station-specific staff roles are delivered. */
    @GetMapping("/preparation")
    public OrderDtos.PreparationQueueResponse list(
            @RequestParam PreparationStation station,
            @RequestParam(required = false) PreparationTaskStatus status) {
        return orderService.listPreparation(station, status);
    }

    /** ADMIN-only until authenticated station-specific staff roles are delivered. */
    @PutMapping("/{orderId}/preparation/{station}/status")
    public OrderDtos.PreparationTaskResponse update(
            @PathVariable Long orderId,
            @PathVariable PreparationStation station,
            @RequestBody(required = false) OrderDtos.StatusUpdateRequest request) {
        return orderService.updatePreparationStatus(orderId, station, request == null ? null : request.status());
    }
}
