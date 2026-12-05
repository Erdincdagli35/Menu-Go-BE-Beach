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
        if (isManager(authentication)) {
            throw new OrderException(HttpStatus.FORBIDDEN, "Only administrators can view unassigned staff");
        }
        return service.listUnassigned();
    }

    @GetMapping
    public List<StaffManagementDtos.StaffResponse> list(@RequestParam Long locationId, Authentication authentication) {
        if (isManager(authentication)) return service.listForManager(locationId, (StaffPrincipal) authentication.getPrincipal());
        return service.list(locationId);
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

    @PutMapping("/{staffId}/locations/{locationId}/role")
    public StaffManagementDtos.StaffResponse assignRole(
            @PathVariable Long staffId, @PathVariable Long locationId,
            @RequestBody(required = false) StaffManagementDtos.UpdateStaffRoleRequest request,
            Authentication authentication) {
        if (isManager(authentication)) return service.assignRoleForManager(staffId, locationId, request,
                (StaffPrincipal) authentication.getPrincipal());
        return service.assignRole(staffId, locationId, request);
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
