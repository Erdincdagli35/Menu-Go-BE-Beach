package com.edsoft.ed.soft.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;

/**
 * Shared database-backed failed-login throttling. Only hashes of the username and client address are persisted.
 * The client address is taken from the servlet connection; forwarded headers are deliberately not trusted here.
 */
@Service
public class AdminLoginAttemptService {
    private final JdbcTemplate jdbc;
    private final int maxFailures;
    private final Duration window;

    public AdminLoginAttemptService(JdbcTemplate jdbc,
            @Value("${app.security.login-rate-limit.max-failures:5}") int maxFailures,
            @Value("${app.security.login-rate-limit.window-seconds:900}") long windowSeconds) {
        if (maxFailures < 1 || windowSeconds < 1) {
            throw new IllegalArgumentException("Admin login rate-limit settings must be positive");
        }
        this.jdbc = jdbc;
        this.maxFailures = maxFailures;
        this.window = Duration.ofSeconds(windowSeconds);
    }

    @Transactional(readOnly = true)
    public boolean isBlocked(String username, String remoteAddress) {
        OffsetDateTime since = OffsetDateTime.ofInstant(Instant.now().minus(window), ZoneOffset.UTC);
        String userHash = hash(normalize(username));
        String ipHash = hash(remoteAddress == null ? "unknown" : remoteAddress);
        Integer userFailures = jdbc.queryForObject(
                "SELECT COUNT(*) FROM admin_login_attempts WHERE username_hash = ? AND attempted_at >= ?",
                Integer.class, userHash, since);
        Integer ipFailures = jdbc.queryForObject(
                "SELECT COUNT(*) FROM admin_login_attempts WHERE ip_hash = ? AND attempted_at >= ?",
                Integer.class, ipHash, since);
        return userFailures != null && userFailures >= maxFailures
                || ipFailures != null && ipFailures >= maxFailures;
    }

    @Transactional
    public void recordFailure(String username, String remoteAddress) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("DELETE FROM admin_login_attempts WHERE attempted_at < ?",
                now.minus(window.multipliedBy(2)));
        jdbc.update("INSERT INTO admin_login_attempts (username_hash, ip_hash, attempted_at) VALUES (?, ?, ?)",
                hash(normalize(username)), hash(remoteAddress == null ? "unknown" : remoteAddress), now);
    }

    @Transactional
    public void clearUsernameFailures(String username) {
        jdbc.update("DELETE FROM admin_login_attempts WHERE username_hash = ?", hash(normalize(username)));
    }

    public long retryAfterSeconds() { return window.toSeconds(); }

    private static String normalize(String username) {
        return username == null ? "" : username.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }
}
