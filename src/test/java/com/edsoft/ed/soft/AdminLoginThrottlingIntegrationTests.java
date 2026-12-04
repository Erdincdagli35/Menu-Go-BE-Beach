package com.edsoft.ed.soft;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:admin-login-throttle;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=update",
        "app.security.admin.username=admin",
        "app.security.admin.password=StrongTestPassword123!",
        "app.cors.allowed-origins=http://localhost:4200",
        "app.security.login-rate-limit.max-failures=5",
        "app.security.login-rate-limit.window-seconds=900",
        "server.servlet.session.cookie.secure=false"
})
@AutoConfigureMockMvc
class AdminLoginThrottlingIntegrationTests {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void clearAttempts() {
        jdbc.update("DELETE FROM admin_login_attempts");
    }

    @Test
    void blocksFurtherAttemptsAfterFiveFailuresAndReturnsRetryAfter() throws Exception {
        CsrfSession csrf = obtainCsrf();
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(login(csrf, "wrong-password"))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(login(csrf, "wrong-password"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "900"))
                .andExpect(jsonPath("$.authenticated").value(false));
    }

    @Test
    void successfulLoginClearsUsernameFailureHistory() throws Exception {
        CsrfSession csrf = obtainCsrf();
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(login(csrf, "wrong-password"))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(login(csrf, "StrongTestPassword123!"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true));
        mockMvc.perform(login(csrf, "wrong-password"))
                .andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder login(
            CsrfSession csrf, String password) {
        return post("/api/auth/login").session(csrf.session())
                .header("X-XSRF-TOKEN", csrf.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin\",\"password\":\"" + password + "\"}");
    }

    private CsrfSession obtainCsrf() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk()).andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session);
        return new CsrfSession(session, body.get("token").asText());
    }

    private record CsrfSession(MockHttpSession session, String token) {}
}
