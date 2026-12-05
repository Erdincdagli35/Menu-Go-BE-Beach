package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService orderService;
    private final CustomerSessionService customerSessions;
    private final OrderRateLimitService orderRateLimit;

    public OrderController(OrderService orderService, CustomerSessionService customerSessions,
            OrderRateLimitService orderRateLimit) {
        this.orderService = orderService;
        this.customerSessions = customerSessions;
        this.orderRateLimit = orderRateLimit;
    }

    /** Public, but bound to a verified umbrella: the caller must present the customer session token obtained from
     * POST /api/public/customer-sessions in the X-Customer-Session header. */
    @PostMapping
    public ResponseEntity<OrderDtos.OrderResponse> create(@RequestBody(required = false) OrderDtos.CreateOrderRequest request,
            @RequestHeader(value = "X-Customer-Session", required = false) String customerSession) {
        CustomerSession activeSession = customerSessions.requireActive(customerSession);
        orderRateLimit.consume(activeSession.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.create(request, customerSession));
    }

    /** Public read-only tracking, scoped to one order by a separate high-entropy capability. */
    @GetMapping("/public/{id}/status")
    public OrderDtos.TrackedOrderResponse track(@PathVariable Long id,
            @RequestHeader(value = "X-Order-Tracking-Token", required = false) String token) {
        return orderService.track(id, token);
    }

    /** ADMIN sees all orders; MANAGER sees their location; WAITER sees READY orders at their location. */
    @GetMapping
    public OrderDtos.PageResponse list(@RequestParam(required = false) String status,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size,
                                       Authentication authentication) {
        if (hasRole(authentication, "ADMIN")) return orderService.list(status, page, size);
        if (authentication != null && authentication.getPrincipal() instanceof StaffPrincipal staff) {
            if ("MANAGER".equals(staff.role())) {
                return orderService.list(status, page, size, staff.locationId(), false);
            }
            if ("WAITER".equals(staff.role())) {
                return orderService.list(null, page, size, staff.locationId(), true);
            }
        }
        throw new OrderException(HttpStatus.FORBIDDEN, "This role cannot view operational orders");
    }

    /** Only ADMIN may manage all order states; WAITER may confirm delivery of a READY order in their location. */
    @PutMapping("/{id}/status")
    public OrderDtos.OrderResponse updateStatus(@PathVariable Long id,
                                                @RequestBody(required = false) OrderDtos.StatusUpdateRequest request,
                                                Authentication authentication) {
        if (hasRole(authentication, "ADMIN")) return orderService.updateStatus(id, request);
        if (authentication != null && authentication.getPrincipal() instanceof StaffPrincipal staff
                && "WAITER".equals(staff.role())) {
            return orderService.updateStatus(id, request, staff.locationId(), true);
        }
        throw new OrderException(HttpStatus.FORBIDDEN, "Only a waiter may confirm delivery");
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> ("ROLE_" + role).equals(authority.getAuthority()));
    }
}
