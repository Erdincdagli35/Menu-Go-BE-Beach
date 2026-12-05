package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;

import java.util.List;

@RestController
@RequestMapping("/api/admin/staff")
public class StaffManagementController {
    private final StaffManagementService service;

    public StaffManagementController(StaffManagementService service) {
        this.service = service;
    }

    @GetMapping("/unassigned")
    public List<StaffManagementDtos.StaffResponse> listUnassigned(Authentication authentication) {
        return list(authentication);
    }

    @GetMapping
    public List<StaffManagementDtos.StaffResponse> list(Authentication authentication) {
        if (isManager(authentication)) return service.listForManager(null, (StaffPrincipal) authentication.getPrincipal());
        return service.listAll();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StaffManagementDtos.StaffResponse create(
            @RequestBody(required = false) StaffManagementDtos.CreateStaffRequest request,
            Authentication authentication) {
        if (isManager(authentication)) return service.createForManager(request, (StaffPrincipal) authentication.getPrincipal());
        return service.create(request);
    }

    @PutMapping("/{staffId}")
    public StaffManagementDtos.StaffResponse update(
            @PathVariable Long staffId,
            @RequestBody(required = false) StaffManagementDtos.UpdateStaffRequest request) {
        return service.update(staffId, request);
    }

    @PutMapping("/{staffId}/role")
    public StaffManagementDtos.StaffResponse updateRole(
            @PathVariable Long staffId,
            @RequestBody(required = false) StaffManagementDtos.UpdateStaffRoleRequest request,
            Authentication authentication) {
        if (isManager(authentication) && request != null
                && "MANAGER".equalsIgnoreCase(request.role())) {
            throw new OrderException(HttpStatus.FORBIDDEN, "Managers cannot assign the MANAGER role");
        }
        return service.updateRole(staffId, request);
    }

    @PutMapping("/{staffId}/locations/{locationId}/role")
    public StaffManagementDtos.StaffResponse assignRole(
            @PathVariable Long staffId, @PathVariable Long locationId,
            @RequestBody(required = false) StaffManagementDtos.UpdateStaffRoleRequest request) {
        throw new OrderException(HttpStatus.GONE, "Location-based staff assignments are no longer supported");
    }

    private boolean isManager(Authentication authentication) {
        return authentication != null && authentication.getPrincipal() instanceof StaffPrincipal staff
                && "MANAGER".equals(staff.role());
    }

    @DeleteMapping("/{staffId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable Long staffId) {
        service.deactivate(staffId);
    }
}
