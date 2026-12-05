package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
public class OrderPreparationController {
    private final OrderService orderService;

    public OrderPreparationController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/preparation")
    public OrderDtos.PreparationQueueResponse list(
            @RequestParam PreparationStation station,
            @RequestParam(required = false) PreparationTaskStatus status,
            Authentication authentication) {
        StaffPrincipal staff = requireReadAccess(authentication, station);
        return orderService.listPreparation(station, status, staff == null ? null : staff.locationId());
    }

    @PutMapping("/{orderId}/preparation/{station}/status")
    public OrderDtos.PreparationTaskResponse update(
            @PathVariable Long orderId,
            @PathVariable PreparationStation station,
            @RequestBody(required = false) OrderDtos.StatusUpdateRequest request,
            Authentication authentication) {
        StaffPrincipal staff = requireWriteAccess(authentication, station);
        return orderService.updatePreparationStatus(orderId, station,
                request == null ? null : request.status(), staff == null ? null : staff.locationId());
    }

    /** ADMIN can operate globally; MANAGER can read both station queues within their assigned location. */
    private StaffPrincipal requireReadAccess(Authentication authentication, PreparationStation station) {
        if (hasRole(authentication, "ADMIN")) return null;
        if (!(authentication.getPrincipal() instanceof StaffPrincipal staff)) {
            throw new OrderException(HttpStatus.FORBIDDEN, "Staff role is required");
        }
        boolean allowed = "MANAGER".equals(staff.role()) || station.name().equals(staff.role());
        if (!allowed) throw new OrderException(HttpStatus.FORBIDDEN, "This station is outside your role");
        return staff;
    }

    /** Only the matching station role may advance preparation tasks. */
    private StaffPrincipal requireWriteAccess(Authentication authentication, PreparationStation station) {
        if (hasRole(authentication, "ADMIN")) return null;
        if (!(authentication.getPrincipal() instanceof StaffPrincipal staff)
                || !station.name().equals(staff.role())) {
            throw new OrderException(HttpStatus.FORBIDDEN, "Only the assigned station role may update this task");
        }
        return staff;
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> ("ROLE_" + role).equals(authority.getAuthority()));
    }
}
