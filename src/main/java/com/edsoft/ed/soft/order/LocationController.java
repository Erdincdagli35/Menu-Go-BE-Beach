package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
public class LocationController {
    private final LocationService service;
    public LocationController(LocationService service) { this.service = service; }

    @GetMapping("/api/public/locations/resolve")
    public OrderDtos.LocationResponse resolve(@RequestParam String token) { return service.resolve(token); }

    @GetMapping("/api/public/locations")
    public List<OrderDtos.LocationResponse> listActive() { return service.listActive(); }

    @GetMapping("/api/admin/locations")
    public List<OrderDtos.LocationResponse> list() { return service.list(); }

    @PostMapping("/api/admin/locations")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderDtos.LocationCreatedResponse create(@RequestBody(required = false) OrderDtos.CreateLocationRequest request) {
        if (request == null) throw new OrderException(HttpStatus.BAD_REQUEST, "Request body is required");
        return service.create(request.displayName(), request.locationType());
    }

    @PostMapping("/api/admin/locations/{id}/qr-token")
    public OrderDtos.LocationCreatedResponse rotate(@PathVariable Long id) { return service.rotate(id); }

    @DeleteMapping("/api/admin/locations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable Long id) { service.deactivate(id); }
}
