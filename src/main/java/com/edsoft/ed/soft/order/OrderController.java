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

    /** MANAGER and ADMIN see all orders; WAITER sees READY orders across all locations. */
    @GetMapping
    public OrderDtos.PageResponse list(@RequestParam(required = false) String status,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size,
                                       Authentication authentication) {
        if (hasRole(authentication, "ADMIN")) return orderService.list(status, page, size);
        if (authentication != null && authentication.getPrincipal() instanceof StaffPrincipal staff) {
            if ("MANAGER".equals(staff.role())) {
                return orderService.list(status, page, size);
            }
            if ("WAITER".equals(staff.role())) {
                return orderService.list(null, page, size, null, true, staff.staffId());
            }
        }
        throw new OrderException(HttpStatus.FORBIDDEN, "This role cannot view operational orders");
    }

    /** MANAGER and ADMIN can manage all orders; WAITER may confirm delivery of READY orders globally. */
    @PutMapping("/{id}/status")
    public OrderDtos.OrderResponse updateStatus(@PathVariable Long id,
                                                @RequestBody(required = false) OrderDtos.StatusUpdateRequest request,
                                                Authentication authentication) {
        if (hasRole(authentication, "ADMIN")) return orderService.updateStatus(id, request);
        if (authentication != null && authentication.getPrincipal() instanceof StaffPrincipal manager
                && "MANAGER".equals(manager.role())) {
            return orderService.updateStatus(id, request);
        }
        if (authentication != null && authentication.getPrincipal() instanceof StaffPrincipal staff
                && "WAITER".equals(staff.role())) {
            return orderService.updateStatus(id, request, null, true, staff.staffId());
        }
        throw new OrderException(HttpStatus.FORBIDDEN, "This role cannot update the requested order state");
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> ("ROLE_" + role).equals(authority.getAuthority()));
    }
}
