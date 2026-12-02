package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
public class CustomerSessionController {
    private final CustomerSessionService service;

    public CustomerSessionController(CustomerSessionService service) { this.service = service; }

    /** Public: exchanges a scanned umbrella QR token for a customer session token (returned once, hashed at rest). */
    @PostMapping("/api/public/customer-sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderDtos.CustomerSessionResponse create(@RequestBody(required = false) OrderDtos.CreateCustomerSessionRequest request) {
        return service.create(request == null ? null : request.qrToken());
    }
}
