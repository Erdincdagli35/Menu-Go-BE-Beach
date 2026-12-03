package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/staff")
public class StaffManagementController {
    private final StaffManagementService service;

    public StaffManagementController(StaffManagementService service) {
        this.service = service;
    }

    @GetMapping
    public List<StaffManagementDtos.StaffResponse> list(@RequestParam Long locationId) {
        return service.list(locationId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StaffManagementDtos.StaffResponse create(
            @RequestBody(required = false) StaffManagementDtos.CreateStaffRequest request) {
        return service.create(request);
    }

    @PutMapping("/{staffId}")
    public StaffManagementDtos.StaffResponse update(
            @PathVariable Long staffId,
            @RequestBody(required = false) StaffManagementDtos.UpdateStaffRequest request) {
        return service.update(staffId, request);
    }

    @PutMapping("/{staffId}/locations/{locationId}/role")
    public StaffManagementDtos.StaffResponse assignRole(
            @PathVariable Long staffId, @PathVariable Long locationId,
            @RequestBody(required = false) StaffManagementDtos.UpdateStaffRoleRequest request) {
        return service.assignRole(staffId, locationId, request);
    }

    @DeleteMapping("/{staffId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable Long staffId) {
        service.deactivate(staffId);
    }
}
