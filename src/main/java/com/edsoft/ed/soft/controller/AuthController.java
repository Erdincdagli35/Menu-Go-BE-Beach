package com.edsoft.ed.soft.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.util.StringUtils;
import com.edsoft.ed.soft.order.StaffAuthService;
import com.edsoft.ed.soft.order.StaffPrincipal;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final AdminLoginAttemptService loginAttempts;
    private final StaffAuthService staffAuthService;

    public AuthController(AuthenticationManager authenticationManager,
                          SecurityContextRepository securityContextRepository,
                          AdminLoginAttemptService loginAttempts,
                          StaffAuthService staffAuthService) {
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.loginAttempts = loginAttempts;
        this.staffAuthService = staffAuthService;
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken csrfToken) {
        return Map.of("headerName", csrfToken.getHeaderName(),
                "parameterName", csrfToken.getParameterName(),
                "token", csrfToken.getToken());
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody(required = false) LoginRequest loginRequest,
                                   HttpServletRequest request,
                                   HttpServletResponse response) {
        if (loginRequest == null || !StringUtils.hasText(loginRequest.username())
                || !StringUtils.hasText(loginRequest.password())) {
            return ResponseEntity.badRequest().body(Map.of(
                    "authenticated", false, "message", "Username and password are required"));
        }
        try {
            if (loginAttempts.isBlocked(loginRequest.username(), request.getRemoteAddr())) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .header(HttpHeaders.RETRY_AFTER, String.valueOf(loginAttempts.retryAfterSeconds()))
                        .body(Map.of("authenticated", false,
                                "message", "Too many failed login attempts. Try again later."));
            }

            Authentication authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(
                            loginRequest.username(), loginRequest.password()));
            loginAttempts.clearUsernameFailures(loginRequest.username());
            request.getSession(true);
            request.changeSessionId();
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            securityContextRepository.saveContext(context, request, response);
            return ResponseEntity.ok(Map.of("authenticated", true,
                    "username", authentication.getName(), "role", "ADMIN"));
        } catch (AuthenticationException exception) {
            SecurityContextHolder.clearContext();
            try {
                loginAttempts.recordFailure(loginRequest.username(), request.getRemoteAddr());
            } catch (DataAccessException databaseException) {
                return databaseUnavailable();
            }
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("authenticated", false,
                            "message", "Invalid username or password"));
        } catch (DataAccessException exception) {
            SecurityContextHolder.clearContext();
            return databaseUnavailable();
        }
    }


    @PostMapping("/staff/login")
    public ResponseEntity<?> staffLogin(@RequestBody(required = false) StaffLoginRequest loginRequest,
                                        HttpServletRequest request,
                                        HttpServletResponse response) {
        if (loginRequest == null || !StringUtils.hasText(loginRequest.username())
                || !StringUtils.hasText(loginRequest.password())
                || loginRequest.locationId() == null || loginRequest.locationId() <= 0) {
            return ResponseEntity.badRequest().body(Map.of(
                    "authenticated", false, "message", "Username, password and locationId are required"));
        }

        String throttleKey = "staff:" + loginRequest.username().trim().toLowerCase(java.util.Locale.ROOT);
        try {
            if (loginAttempts.isBlocked(throttleKey, request.getRemoteAddr())) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .header(HttpHeaders.RETRY_AFTER, String.valueOf(loginAttempts.retryAfterSeconds()))
                        .body(Map.of("authenticated", false,
                                "message", "Too many failed login attempts. Try again later."));
            }

            StaffPrincipal staff = staffAuthService.authenticate(
                    loginRequest.username(), loginRequest.password(), loginRequest.locationId());
            loginAttempts.clearUsernameFailures(throttleKey);
            request.getSession(true);
            request.changeSessionId();
            Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                    staff, null, staff.getAuthorities());
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            securityContextRepository.saveContext(context, request, response);
            return ResponseEntity.ok(Map.of(
                    "authenticated", true,
                    "username", staff.username(),
                    "displayName", staff.displayName(),
                    "role", staff.role(),
                    "locationId", staff.locationId(),
                    "locationName", staff.locationName()));
        } catch (BadCredentialsException exception) {
            SecurityContextHolder.clearContext();
            try {
                loginAttempts.recordFailure(throttleKey, request.getRemoteAddr());
            } catch (DataAccessException databaseException) {
                return databaseUnavailable();
            }
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "authenticated", false, "message", "Invalid username or password"));
        } catch (DataAccessException exception) {
            SecurityContextHolder.clearContext();
            return databaseUnavailable();
        }
    }

    @GetMapping("/me")
    public ResponseEntity<?> currentUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("authenticated", false));
        }
        if (authentication.getPrincipal() instanceof StaffPrincipal staff) {
            return ResponseEntity.ok(Map.of(
                    "authenticated", true,
                    "username", staff.username(),
                    "displayName", staff.displayName(),
                    "role", staff.role(),
                    "locationId", staff.locationId(),
                    "locationName", staff.locationName()));
        }
        return ResponseEntity.ok(Map.of(
                "authenticated", true,
                "username", authentication.getName(),
                "role", "ADMIN"));
    }

    private ResponseEntity<Map<String, Object>> databaseUnavailable() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("authenticated", false,
                        "message", "Login is temporarily unavailable. Please try again."));
    }

    public record LoginRequest(String username, String password) {}
    public record StaffLoginRequest(String username, String password, Long locationId) {}
}
