package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    /**
     * Public, but bound to a verified umbrella: the caller must present the customer session token obtained from
     * POST /api/public/customer-sessions in the X-Customer-Session header. The umbrella comes from that session.
     */
    @PostMapping
    public ResponseEntity<OrderDtos.OrderResponse> create(@RequestBody(required = false) OrderDtos.CreateOrderRequest request,
            @RequestHeader(value = "X-Customer-Session", required = false) String customerSession) {
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.create(request, customerSession));
    }

    /** Public read-only tracking, scoped to one order by a separate high-entropy capability. */
    @GetMapping("/public/{id}/status")
    public OrderDtos.TrackedOrderResponse track(@PathVariable Long id,
            @RequestHeader(value = "X-Order-Tracking-Token", required = false) String token) {
        return orderService.track(id, token);
    }

    /** ADMIN only. */
    @GetMapping
    public OrderDtos.PageResponse list(@RequestParam(required = false) String status,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return orderService.list(status, page, size);
    }

    /** ADMIN only (+ CSRF). */
    @PutMapping("/{id}/status")
    public OrderDtos.OrderResponse updateStatus(@PathVariable Long id,
                                                @RequestBody(required = false) OrderDtos.StatusUpdateRequest request) {
        return orderService.updateStatus(id, request);
    }
}
