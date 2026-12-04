package com.edsoft.ed.soft.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import com.edsoft.ed.soft.order.StaffAuthService;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AuthControllerDatabaseFailureTests {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void returnsServiceUnavailableWhenRateLimitLookupCannotReachDatabase() {
        AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
        SecurityContextRepository contextRepository = mock(SecurityContextRepository.class);
        AdminLoginAttemptService loginAttempts = mock(AdminLoginAttemptService.class);
        when(loginAttempts.isBlocked("admin", "127.0.0.1"))
                .thenThrow(new DataAccessResourceFailureException("database unavailable"));

        AuthController controller = new AuthController(authenticationManager, contextRepository, loginAttempts, mock(StaffAuthService.class));
        HttpServletRequest request = new MockHttpServletRequest();
        HttpServletResponse response = new MockHttpServletResponse();

        var result = controller.login(new AuthController.LoginRequest("admin", "not-a-real-password"),
                request, response);

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, result.getStatusCode());
        verifyNoInteractions(authenticationManager);
    }

    @Test
    void returnsServiceUnavailableWhenFailedAttemptCannotBePersisted() {
        AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
        SecurityContextRepository contextRepository = mock(SecurityContextRepository.class);
        AdminLoginAttemptService loginAttempts = mock(AdminLoginAttemptService.class);
        when(loginAttempts.isBlocked("admin", "127.0.0.1")).thenReturn(false);
        when(authenticationManager.authenticate(org.mockito.ArgumentMatchers.any()))
                .thenThrow(new BadCredentialsException("invalid credentials"));
        org.mockito.Mockito.doThrow(new DataAccessResourceFailureException("database unavailable"))
                .when(loginAttempts).recordFailure("admin", "127.0.0.1");

        AuthController controller = new AuthController(authenticationManager, contextRepository, loginAttempts, mock(StaffAuthService.class));
        HttpServletRequest request = new MockHttpServletRequest();
        HttpServletResponse response = new MockHttpServletResponse();

        var result = controller.login(new AuthController.LoginRequest("admin", "not-a-real-password"),
                request, response);

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, result.getStatusCode());
    }
}
