package com.edsoft.ed.soft.order;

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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:staffapi;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=update",
        "app.security.admin.username=admin",
        "app.security.admin.password=StrongTestPassword123!",
        "app.cors.allowed-origins=http://localhost:4200",
        "server.servlet.session.cookie.secure=false"
})
@AutoConfigureMockMvc
class StaffManagementApiIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwordEncoder;

    private Admin admin;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.update("UPDATE waiter_assignment_state SET last_staff_id = NULL WHERE id = 1");
        jdbc.update("DELETE FROM customer_orders");
        jdbc.update("DELETE FROM staff_user_location_roles");
        jdbc.update("DELETE FROM staff_users");
        admin = login();
    }

    @Test
    void staffEndpointsRequireAuthenticatedAdminSession() throws Exception {
        mvc.perform(get("/api/admin/staff")).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/staff").contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("anonymous.user", "WAITER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCreatesGlobalStaffWithRequiredRoleAndNeverExposesPasswordHash() throws Exception {
        MvcResult result = mvc.perform(admin(post("/api/admin/staff")).content(createBody("Barista.One", "BAR")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("barista.one"))
                .andExpect(jsonPath("$.displayName").value("Barista One"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.role").value("BAR"))
                .andExpect(jsonPath("$.locationId").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();
        long staffId = json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        String storedHash = jdbc.queryForObject("SELECT password_hash FROM staff_users WHERE id = ?", String.class, staffId);
        assertNotEquals("AtLeast12Chars!", storedHash);
        assertTrue(passwordEncoder.matches("AtLeast12Chars!", storedHash));
    }

    @Test
    void sixCharacterStaffPasswordIsAcceptedAndStillStoredAsHash() throws Exception {
        MvcResult result = mvc.perform(admin(post("/api/admin/staff"))
                        .content(json.writeValueAsString(Map.of("username", "short.pass", "password", "bar123",
                                "displayName", "Short Password Staff", "role", "BAR"))))
                .andExpect(status().isCreated()).andReturn();
        long staffId = json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        String storedHash = jdbc.queryForObject("SELECT password_hash FROM staff_users WHERE id = ?", String.class, staffId);
        assertNotEquals("bar123", storedHash);
        assertTrue(passwordEncoder.matches("bar123", storedHash));
    }

    @Test
    void roleIsMandatoryAndLocationPayloadIsRejected() throws Exception {
        mvc.perform(admin(post("/api/admin/staff")).content(json.writeValueAsString(Map.of(
                        "username", "missing.role", "password", "AtLeast12Chars!", "displayName", "Missing Role"))))
                .andExpect(status().isBadRequest());
        mvc.perform(admin(post("/api/admin/staff")).content(json.writeValueAsString(Map.of(
                        "username", "with.location", "password", "AtLeast12Chars!", "displayName", "With Location",
                        "locationId", 42, "role", "BAR"))))
                .andExpect(status().isBadRequest());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM staff_users", Integer.class));
    }

    @Test
    void duplicateUsernameIsRejectedAfterNormalization() throws Exception {
        mvc.perform(admin(post("/api/admin/staff")).content(createBody("same.user", "WAITER")))
                .andExpect(status().isCreated());
        mvc.perform(admin(post("/api/admin/staff")).content(createBody(" SAME.USER ", "BAR")))
                .andExpect(status().isConflict());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM staff_users WHERE username = 'same.user'", Integer.class));
    }

    @Test
    void globalListAndRoleUpdateDoNotUseLocation() throws Exception {
        long staffId = createStaff("multi.location", "WAITER");
        mvc.perform(admin(get("/api/admin/staff")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].role").value("WAITER"));
        mvc.perform(admin(put("/api/admin/staff/" + staffId + "/role")).content("{\"role\":\"KITCHEN\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("KITCHEN"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM staff_user_location_roles WHERE staff_user_id = ?",
                Integer.class, staffId));
    }

    @Test
    void profileCanBeUpdatedAndStaffCanBeSoftDeactivated() throws Exception {
        long staffId = createStaff("profile.user", "WAITER");
        mvc.perform(admin(put("/api/admin/staff/" + staffId))
                        .content("{\"displayName\":\"Updated Name\",\"active\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Updated Name"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.role").value("WAITER"));
        mvc.perform(admin(delete("/api/admin/staff/" + staffId))).andExpect(status().isNoContent());
        assertFalse(jdbc.queryForObject("SELECT active FROM staff_users WHERE id = ?", Boolean.class, staffId));
    }

    private long createStaff(String username, String role) throws Exception {
        MvcResult result = mvc.perform(admin(post("/api/admin/staff")).content(createBody(username, role)))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private String createBody(String username, String role) throws Exception {
        return json.writeValueAsString(Map.of("username", username, "password", "AtLeast12Chars!",
                "displayName", "Barista One", "role", role));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder admin(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) {
        return request.session(admin.session()).header("X-XSRF-TOKEN", admin.token())
                .contentType(MediaType.APPLICATION_JSON);
    }

    private Admin login() throws Exception {
        MvcResult csrfResult = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
        String token = json.readTree(csrfResult.getResponse().getContentAsString()).get("token").asText();
        MockHttpSession session = (MockHttpSession) csrfResult.getRequest().getSession(false);
        MvcResult loginResult = mvc.perform(post("/api/auth/login").session(session)
                        .header("X-XSRF-TOKEN", token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"StrongTestPassword123!\"}"))
                .andExpect(status().isOk()).andReturn();
        return new Admin((MockHttpSession) loginResult.getRequest().getSession(false), token);
    }

    private record Admin(MockHttpSession session, String token) {}
}
