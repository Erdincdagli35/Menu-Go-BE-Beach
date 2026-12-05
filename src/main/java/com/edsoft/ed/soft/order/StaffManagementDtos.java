package com.edsoft.ed.soft.order;

import java.time.Instant;

public final class StaffManagementDtos {
    private StaffManagementDtos() {}

    /** locationId is retained only for rejecting legacy location-scoped payloads. */
    public record CreateStaffRequest(String username, String password, String displayName,
                                     Long locationId, String role) {}
    public record UpdateStaffRequest(String displayName, Boolean active) {}
    public record UpdateStaffRoleRequest(String role) {}
    public record StaffResponse(Long id, String username, String displayName, boolean active,
                                Long locationId, String locationName, String role,
                                Instant createdAt, Instant updatedAt) {}
}