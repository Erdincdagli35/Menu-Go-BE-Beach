package com.edsoft.ed.soft.order;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class StaffAuthService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    public StaffAuthService(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Resolves the staff role from manager-maintained assignments. Location is deliberately
     * not a login choice or an operational access boundary. A staff account must have one
     * unambiguous role; the role controls the work queue across all locations.
     */
    @Transactional(readOnly = true)
    public StaffPrincipal authenticate(String rawUsername, String password) {
        if (rawUsername == null || rawUsername.isBlank() || password == null || password.isEmpty()) {
            throw new BadCredentialsException("Invalid staff credentials");
        }

        String username = rawUsername.trim().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT u.id, u.username, u.password_hash, u.display_name,
                       MIN(l.id) AS location_id, MIN(l.display_name) AS location_name, r.role
                FROM staff_users u
                JOIN staff_user_location_roles r ON r.staff_user_id = u.id
                JOIN venue_locations l ON l.id = r.location_id
                WHERE u.username = ? AND u.active = TRUE AND l.active = TRUE
                GROUP BY u.id, u.username, u.password_hash, u.display_name, r.role
                """, username);

        if (rows.size() != 1) {
            throw new BadCredentialsException("Invalid staff credentials or ambiguous role assignment");
        }
        Map<String, Object> row = rows.get(0);
        String passwordHash = (String) row.get("password_hash");
        if (passwordHash == null || !passwordEncoder.matches(password, passwordHash)) {
            throw new BadCredentialsException("Invalid staff credentials");
        }

        return new StaffPrincipal(
                ((Number) row.get("id")).longValue(),
                (String) row.get("username"),
                (String) row.get("display_name"),
                ((Number) row.get("location_id")).longValue(),
                (String) row.get("location_name"),
                (String) row.get("role"));
    }

    /**
     * Compatibility overload for existing callers. The supplied location is intentionally ignored.
     */
    @Deprecated
    public StaffPrincipal authenticate(String rawUsername, String password, Long ignoredLocationId) {
        return authenticate(rawUsername, password);
    }
}
