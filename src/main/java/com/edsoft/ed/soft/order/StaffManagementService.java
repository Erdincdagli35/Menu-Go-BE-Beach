package com.edsoft.ed.soft.order;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class StaffManagementService {
    private static final Set<String> ROLES = Set.of("MANAGER", "WAITER", "KITCHEN", "BAR");

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final VenueLocationRepository locations;

    public StaffManagementService(JdbcTemplate jdbc, PasswordEncoder passwordEncoder,
                                  VenueLocationRepository locations) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.locations = locations;
    }

    @Transactional
    public StaffManagementDtos.StaffResponse create(StaffManagementDtos.CreateStaffRequest request) {
        if (request == null) throw badRequest("Request body is required");
        String username = normalizeUsername(request.username());
        String displayName = requiredDisplayName(request.displayName());
        validatePassword(request.password());
        boolean hasLocation = request.locationId() != null;
        boolean hasRole = request.role() != null && !request.role().isBlank();
        if (hasLocation != hasRole) throw badRequest("locationId and role must be provided together");
        String role = hasRole ? normalizeRole(request.role()) : null;
        VenueLocation location = hasLocation ? activeLocation(request.locationId()) : null;

        if (jdbc.queryForObject("SELECT COUNT(*) FROM staff_users WHERE username = ?", Integer.class, username) > 0) {
            throw new OrderException(HttpStatus.CONFLICT, "Username is already in use");
        }

        KeyHolder keyHolder = new GeneratedKeyHolder();
        try {
            jdbc.update(connection -> {
                PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO staff_users (username, password_hash, display_name, active) VALUES (?, ?, ?, TRUE)",
                        Statement.RETURN_GENERATED_KEYS);
                statement.setString(1, username);
                statement.setString(2, passwordEncoder.encode(request.password()));
                statement.setString(3, displayName);
                return statement;
            }, keyHolder);
        } catch (DuplicateKeyException exception) {
            throw new OrderException(HttpStatus.CONFLICT, "Username is already in use");
        }

        Map<String, Object> generatedKeys = keyHolder.getKeys();
        Object generatedId = generatedKeys == null ? null : generatedKeys.get("ID");
        if (generatedId == null && generatedKeys != null) generatedId = generatedKeys.get("id");
        if (!(generatedId instanceof Number key)) {
            throw new IllegalStateException("Staff identity insert did not return an id");
        }
        long staffId = key.longValue();
        if (location != null) {
            jdbc.update("INSERT INTO staff_user_location_roles (staff_user_id, location_id, role) VALUES (?, ?, ?)",
                    staffId, location.getId(), role);
            return findForLocation(staffId, location.getId());
        }
        return findUnassigned(staffId);
    }

    @Transactional(readOnly = true)
    public List<StaffManagementDtos.StaffResponse> listUnassigned() {
        return jdbc.query("""
                SELECT u.id, u.username, u.display_name, u.active,
                       CAST(NULL AS BIGINT) AS location_id,
                       CAST(NULL AS VARCHAR(80)) AS location_name,
                       CAST(NULL AS VARCHAR(20)) AS role, u.created_at, u.updated_at
                FROM staff_users u
                WHERE NOT EXISTS (
                    SELECT 1 FROM staff_user_location_roles r WHERE r.staff_user_id = u.id
                )
                ORDER BY u.display_name, u.id
                """, (rs, row) -> new StaffManagementDtos.StaffResponse(
                rs.getLong("id"), rs.getString("username"), rs.getString("display_name"),
                rs.getBoolean("active"), null, null, null,
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant()));
    }

    private StaffManagementDtos.StaffResponse findUnassigned(Long staffId) {
        return jdbc.queryForObject("""
                SELECT u.id, u.username, u.display_name, u.active,
                       CAST(NULL AS BIGINT) AS location_id,
                       CAST(NULL AS VARCHAR(80)) AS location_name,
                       CAST(NULL AS VARCHAR(20)) AS role, u.created_at, u.updated_at
                FROM staff_users u WHERE u.id = ?
                """, (rs, row) -> new StaffManagementDtos.StaffResponse(
                rs.getLong("id"), rs.getString("username"), rs.getString("display_name"),
                rs.getBoolean("active"), null, null, null,
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant()), staffId);
    }

    @Transactional(readOnly = true)
    public List<StaffManagementDtos.StaffResponse> list(Long locationId) {
        VenueLocation location = activeLocation(locationId);
        return jdbc.query("""
                SELECT u.id, u.username, u.display_name, u.active, l.id AS location_id,
                       l.display_name AS location_name, r.role, u.created_at, u.updated_at
                FROM staff_users u
                JOIN staff_user_location_roles r ON r.staff_user_id = u.id
                JOIN venue_locations l ON l.id = r.location_id
                WHERE r.location_id = ?
                ORDER BY u.display_name, u.id
                """, (rs, row) -> new StaffManagementDtos.StaffResponse(
                rs.getLong("id"), rs.getString("username"), rs.getString("display_name"),
                rs.getBoolean("active"), rs.getLong("location_id"), rs.getString("location_name"),
                rs.getString("role"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant()), location.getId());
    }

    @Transactional
    public StaffManagementDtos.StaffResponse update(Long staffId,
                                                     StaffManagementDtos.UpdateStaffRequest request) {
        if (request == null || request.active() == null) {
            throw badRequest("displayName and active are required");
        }
        String displayName = requiredDisplayName(request.displayName());
        int changed = jdbc.update("UPDATE staff_users SET display_name = ?, active = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                displayName, request.active(), staffId);
        if (changed == 0) throw notFound("Staff user not found");
        return jdbc.queryForObject("""
                SELECT u.id, u.username, u.display_name, u.active, CAST(NULL AS BIGINT) AS location_id,
                       CAST(NULL AS VARCHAR(80)) AS location_name, CAST(NULL AS VARCHAR(20)) AS role,
                       u.created_at, u.updated_at
                FROM staff_users u WHERE u.id = ?
                """, (rs, row) -> new StaffManagementDtos.StaffResponse(
                rs.getLong("id"), rs.getString("username"), rs.getString("display_name"),
                rs.getBoolean("active"), null, null, null,
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant()), staffId);
    }

    @Transactional
    public StaffManagementDtos.StaffResponse assignRole(Long staffId, Long locationId,
                                                         StaffManagementDtos.UpdateStaffRoleRequest request) {
        if (request == null) throw badRequest("Request body is required");
        String role = normalizeRole(request.role());
        VenueLocation location = activeLocation(locationId);
        Integer staffCount = jdbc.queryForObject("SELECT COUNT(*) FROM staff_users WHERE id = ? AND active = TRUE",
                Integer.class, staffId);
        if (staffCount == null || staffCount == 0) throw notFound("Active staff user not found");

        int changed = jdbc.update("""
                UPDATE staff_user_location_roles SET role = ?
                WHERE staff_user_id = ? AND location_id = ?
                """, role, staffId, location.getId());
        if (changed == 0) {
            jdbc.update("INSERT INTO staff_user_location_roles (staff_user_id, location_id, role) VALUES (?, ?, ?)",
                    staffId, location.getId(), role);
        }
        return findForLocation(staffId, location.getId());
    }

    @Transactional
    public void deactivate(Long staffId) {
        int changed = jdbc.update("UPDATE staff_users SET active = FALSE, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                staffId);
        if (changed == 0) throw notFound("Staff user not found");
    }

    /** Manager operations are strictly constrained to the location bound to the authenticated session. */
    @Transactional(readOnly = true)
    public List<StaffManagementDtos.StaffResponse> listForManager(Long locationId, StaffPrincipal manager) {
        requireManagerLocation(locationId, manager);
        return list(locationId);
    }

    @Transactional
    public StaffManagementDtos.StaffResponse createForManager(
            StaffManagementDtos.CreateStaffRequest request, StaffPrincipal manager) {
        if (request == null) throw badRequest("Request body is required");
        if (manager == null || !"MANAGER".equals(manager.role())) {
            throw new OrderException(HttpStatus.FORBIDDEN, "Manager access required");
        }
        if (request.locationId() != null) requireManagerLocation(request.locationId(), manager);
        if (request.role() != null && "MANAGER".equalsIgnoreCase(request.role().trim())) {
            throw new OrderException(HttpStatus.FORBIDDEN, "Managers cannot create another manager account");
        }
        return create(request);
    }

    @Transactional
    public StaffManagementDtos.StaffResponse assignRoleForManager(
            Long staffId, Long locationId, StaffManagementDtos.UpdateStaffRoleRequest request,
            StaffPrincipal manager) {
        requireManagerLocation(locationId, manager);
        if (request != null && request.role() != null && "MANAGER".equalsIgnoreCase(request.role().trim())) {
            throw new OrderException(HttpStatus.FORBIDDEN, "Managers cannot assign the MANAGER role");
        }
        Integer anyAssignmentCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM staff_user_location_roles WHERE staff_user_id = ?",
                Integer.class, staffId);
        Integer locationAssignmentCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM staff_user_location_roles WHERE staff_user_id = ? AND location_id = ?",
                Integer.class, staffId, locationId);
        if (anyAssignmentCount != null && anyAssignmentCount > 0
                && (locationAssignmentCount == null || locationAssignmentCount == 0)) {
            throw new OrderException(HttpStatus.NOT_FOUND, "Staff assignment not found in your location");
        }
        return assignRole(staffId, locationId, request);
    }

    private void requireManagerLocation(Long locationId, StaffPrincipal manager) {
        if (manager == null || !"MANAGER".equals(manager.role())
                || locationId == null || !locationId.equals(manager.locationId())) {
            throw new OrderException(HttpStatus.FORBIDDEN, "Manager access is limited to the assigned location");
        }
    }

    private StaffManagementDtos.StaffResponse findForLocation(Long staffId, Long locationId) {
        return jdbc.queryForObject("""
                SELECT u.id, u.username, u.display_name, u.active, l.id AS location_id,
                       l.display_name AS location_name, r.role, u.created_at, u.updated_at
                FROM staff_users u
                JOIN staff_user_location_roles r ON r.staff_user_id = u.id
                JOIN venue_locations l ON l.id = r.location_id
                WHERE u.id = ? AND l.id = ?
                """, (rs, row) -> new StaffManagementDtos.StaffResponse(
                rs.getLong("id"), rs.getString("username"), rs.getString("display_name"),
                rs.getBoolean("active"), rs.getLong("location_id"), rs.getString("location_name"),
                rs.getString("role"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant()), staffId, locationId);
    }

    private VenueLocation activeLocation(Long locationId) {
        if (locationId == null) throw badRequest("locationId is required");
        VenueLocation location = locations.findById(locationId)
                .orElseThrow(() -> notFound("Location not found"));
        if (!location.isActive()) throw new OrderException(HttpStatus.CONFLICT, "Inactive location cannot receive staff assignments");
        return location;
    }

    private String normalizeUsername(String raw) {
        if (raw == null) throw badRequest("username is required");
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (!value.matches("[a-z0-9._-]{3,80}")) {
            throw badRequest("username must be 3-80 characters using letters, numbers, dot, underscore or hyphen");
        }
        return value;
    }

    private String requiredDisplayName(String raw) {
        if (raw == null || raw.isBlank() || raw.trim().length() > 120) {
            throw badRequest("displayName is required and must be at most 120 characters");
        }
        return raw.trim();
    }

    private void validatePassword(String raw) {
        if (raw == null || raw.length() < 12 || raw.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw badRequest("password must be at least 12 characters and at most 72 UTF-8 bytes");
        }
    }

    private String normalizeRole(String raw) {
        String role = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!ROLES.contains(role)) throw badRequest("role must be MANAGER, WAITER, KITCHEN or BAR");
        return role;
    }

    private OrderException badRequest(String message) { return new OrderException(HttpStatus.BAD_REQUEST, message); }
    private OrderException notFound(String message) { return new OrderException(HttpStatus.NOT_FOUND, message); }
}
