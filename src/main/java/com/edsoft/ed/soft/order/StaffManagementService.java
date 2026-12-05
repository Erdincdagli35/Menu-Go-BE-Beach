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
    private final OrderService orderService;

    public StaffManagementService(JdbcTemplate jdbc, PasswordEncoder passwordEncoder,
                                  VenueLocationRepository locations, OrderService orderService) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.locations = locations;
        this.orderService = orderService;
    }

    @Transactional
    public StaffManagementDtos.StaffResponse create(StaffManagementDtos.CreateStaffRequest request) {
        if (request == null) throw badRequest("Request body is required");
        String username = normalizeUsername(request.username());
        String displayName = requiredDisplayName(request.displayName());
        validatePassword(request.password());
        if (request.locationId() != null) throw badRequest("Staff are global; locationId must not be provided");
        String role = normalizeRole(request.role());

        if (jdbc.queryForObject("SELECT COUNT(*) FROM staff_users WHERE username = ?", Integer.class, username) > 0) {
            throw new OrderException(HttpStatus.CONFLICT, "Username is already in use");
        }

        KeyHolder keyHolder = new GeneratedKeyHolder();
        try {
            jdbc.update(connection -> {
                PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO staff_users (username, password_hash, display_name, active, role) VALUES (?, ?, ?, TRUE, ?)",
                        Statement.RETURN_GENERATED_KEYS);
                statement.setString(1, username);
                statement.setString(2, passwordEncoder.encode(request.password()));
                statement.setString(3, displayName);
                statement.setString(4, role);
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
        if ("WAITER".equals(role)) orderService.assignReadyOrders();
        return jdbc.queryForObject("""
                SELECT u.id, u.username, u.display_name, u.active,
                       CAST(NULL AS BIGINT) AS location_id, CAST(NULL AS VARCHAR(80)) AS location_name,
                       u.role, u.created_at, u.updated_at
                FROM staff_users u WHERE u.id = ?
                """, (rs, row) -> new StaffManagementDtos.StaffResponse(
                rs.getLong("id"), rs.getString("username"), rs.getString("display_name"),
                rs.getBoolean("active"), null, null, rs.getString("role"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant()), staffId);
    }

    @Transactional(readOnly = true)
    public List<StaffManagementDtos.StaffResponse> listAll() {
        return jdbc.query("""
                SELECT u.id, u.username, u.display_name, u.active,
                       CAST(NULL AS BIGINT) AS location_id,
                       CAST(NULL AS VARCHAR(80)) AS location_name,
                       u.role AS role, u.created_at, u.updated_at
                FROM staff_users u
                ORDER BY u.display_name, u.id
                """, (rs, row) -> new StaffManagementDtos.StaffResponse(
                rs.getLong("id"), rs.getString("username"), rs.getString("display_name"),
                rs.getBoolean("active"), null, null, rs.getString("role"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant()));
    }

    private StaffManagementDtos.StaffResponse findUnassigned(Long staffId) {
        return jdbc.queryForObject("""
                SELECT u.id, u.username, u.display_name, u.active,
                       CAST(NULL AS BIGINT) AS location_id,
                       CAST(NULL AS VARCHAR(80)) AS location_name,
                       u.role AS role, u.created_at, u.updated_at
                FROM staff_users u WHERE u.id = ?
                """, (rs, row) -> new StaffManagementDtos.StaffResponse(
                rs.getLong("id"), rs.getString("username"), rs.getString("display_name"),
                rs.getBoolean("active"), null, null, rs.getString("role"),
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
        if (!request.active()) {
            jdbc.update("UPDATE customer_orders SET waiter_id = NULL WHERE waiter_id = ? AND status = 'READY'", staffId);
            orderService.assignReadyOrders();
        }
        return jdbc.queryForObject("""
                SELECT u.id, u.username, u.display_name, u.active, CAST(NULL AS BIGINT) AS location_id,
                       CAST(NULL AS VARCHAR(80)) AS location_name, u.role AS role,
                       u.created_at, u.updated_at
                FROM staff_users u WHERE u.id = ?
                """, (rs, row) -> new StaffManagementDtos.StaffResponse(
                rs.getLong("id"), rs.getString("username"), rs.getString("display_name"),
                rs.getBoolean("active"), null, null, rs.getString("role"),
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
        jdbc.update("UPDATE customer_orders SET waiter_id = NULL WHERE waiter_id = ? AND status = 'READY'", staffId);
        orderService.assignReadyOrders();
    }

    /** Manager operations are global and are never scoped to a location. */
    @Transactional(readOnly = true)
    public List<StaffManagementDtos.StaffResponse> listForManager(Long ignoredLocationId, StaffPrincipal manager) {
        requireManager(manager);
        return listAll();
    }

    @Transactional
    public StaffManagementDtos.StaffResponse createForManager(
            StaffManagementDtos.CreateStaffRequest request, StaffPrincipal manager) {
        if (request == null) throw badRequest("Request body is required");
        if (manager == null || !"MANAGER".equals(manager.role())) {
            throw new OrderException(HttpStatus.FORBIDDEN, "Manager access required");
        }
        if (request.locationId() != null) throw badRequest("Staff are global; locationId must not be provided");
        if (request.role() != null && "MANAGER".equalsIgnoreCase(request.role().trim())) {
            throw new OrderException(HttpStatus.FORBIDDEN, "Only an administrator can create a manager account");
        }
        return create(request);
    }

    @Transactional
    public StaffManagementDtos.StaffResponse assignRoleForManager(
            Long staffId, Long locationId, StaffManagementDtos.UpdateStaffRoleRequest request,
            StaffPrincipal manager) {
        requireManager(manager);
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
        throw new OrderException(HttpStatus.GONE, "Location-based staff assignments are no longer supported");
    }

    private void requireManager(StaffPrincipal manager) {
        if (manager == null || !"MANAGER".equals(manager.role())) {
            throw new OrderException(HttpStatus.FORBIDDEN, "Manager access required");
        }
    }

    @Transactional
    public StaffManagementDtos.StaffResponse updateRole(Long staffId, StaffManagementDtos.UpdateStaffRoleRequest request) {
        if (request == null) throw badRequest("role is required");
        String role = normalizeRole(request.role());
        String previousRole = jdbc.queryForObject("SELECT role FROM staff_users WHERE id = ?", String.class, staffId);
        int changed = jdbc.update("UPDATE staff_users SET role = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                role, staffId);
        if (changed == 0) throw notFound("Staff user not found");
        if ("WAITER".equals(previousRole) && !"WAITER".equals(role)) {
            jdbc.update("UPDATE customer_orders SET waiter_id = NULL WHERE waiter_id = ? AND status = 'READY'", staffId);
        }
        if ("WAITER".equals(previousRole) || "WAITER".equals(role)) orderService.assignReadyOrders();
        return jdbc.queryForObject("""
                SELECT u.id, u.username, u.display_name, u.active,
                       CAST(NULL AS BIGINT) AS location_id, CAST(NULL AS VARCHAR(80)) AS location_name,
                       u.role, u.created_at, u.updated_at
                FROM staff_users u WHERE u.id = ?
                """, (rs, row) -> new StaffManagementDtos.StaffResponse(
                rs.getLong("id"), rs.getString("username"), rs.getString("display_name"),
                rs.getBoolean("active"), null, null, rs.getString("role"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant()), staffId);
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
        if (raw == null || raw.length() < 6 || raw.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw badRequest("password must be at least 6 characters and at most 72 UTF-8 bytes");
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
