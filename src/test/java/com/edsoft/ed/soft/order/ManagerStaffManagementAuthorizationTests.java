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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:managerstaff;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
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
class ManagerStaffManagementAuthorizationTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired StaffManagementService staffManagement;

    private ManagerSession manager;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.update("DELETE FROM customer_orders");
        jdbc.update("DELETE FROM staff_user_location_roles");
        jdbc.update("DELETE FROM staff_users");
        staffManagement.create(new StaffManagementDtos.CreateStaffRequest(
                "manager.user", "AtLeast12Chars!", "Global Manager", null, "MANAGER"));
        staffManagement.create(new StaffManagementDtos.CreateStaffRequest(
                "first.waiter", "AtLeast12Chars!", "First Waiter", null, "WAITER"));
        staffManagement.create(new StaffManagementDtos.CreateStaffRequest(
                "second.waiter", "AtLeast12Chars!", "Second Waiter", null, "WAITER"));
        manager = loginManager();
    }

    @Test
    void managerCanListAllStaffWithoutLocationFilter() throws Exception {
        mvc.perform(get("/api/admin/staff").session(manager.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void managerCanCreateGlobalStaffWithRequiredRole() throws Exception {
        mvc.perform(post("/api/admin/staff").session(manager.session()).header("X-XSRF-TOKEN", manager.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("new.bar", "BAR")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("BAR"))
                .andExpect(jsonPath("$.locationId").value(org.hamcrest.Matchers.nullValue()));

        mvc.perform(post("/api/admin/staff").session(manager.session()).header("X-XSRF-TOKEN", manager.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "no.role", "password", "AtLeast12Chars!",
                                "displayName", "No Role"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void managerCanChangeGlobalRoleWithoutLocation() throws Exception {
        long staffId = staffId("first.waiter");
        mvc.perform(put("/api/admin/staff/" + staffId + "/role")
                        .session(manager.session()).header("X-XSRF-TOKEN", manager.csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"KITCHEN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("KITCHEN"))
                .andExpect(jsonPath("$.locationId").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void managerCannotCreateOrPromoteAnotherManager() throws Exception {
        mvc.perform(post("/api/admin/staff").session(manager.session()).header("X-XSRF-TOKEN", manager.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "new.manager",
                                "password", "AtLeast12Chars!", "displayName", "New Manager", "role", "MANAGER"))))
                .andExpect(status().isForbidden());

        long staffId = staffId("first.waiter");
        mvc.perform(put("/api/admin/staff/" + staffId + "/role")
                        .session(manager.session()).header("X-XSRF-TOKEN", manager.csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"MANAGER\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerCanEditAndDeactivateStaffAcrossAllLocations() throws Exception {
        long staffId = staffId("second.waiter");
        mvc.perform(put("/api/admin/staff/" + staffId).session(manager.session())
                        .header("X-XSRF-TOKEN", manager.csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Changed\",\"active\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Changed"));

        mvc.perform(delete("/api/admin/staff/" + staffId).session(manager.session())
                        .header("X-XSRF-TOKEN", manager.csrf()))
                .andExpect(status().isNoContent());
    }

    private long staffId(String username) {
        return jdbc.queryForObject("SELECT id FROM staff_users WHERE username = ?", Long.class, username);
    }

    private String createBody(String username, String role) throws Exception {
        return json.writeValueAsString(Map.of("username", username, "password", "AtLeast12Chars!",
                "displayName", "New Staff", "role", role));
    }

    private ManagerSession loginManager() throws Exception {
        MvcResult csrfResult = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
        String token = json.readTree(csrfResult.getResponse().getContentAsString()).get("token").asText();
        MockHttpSession session = (MockHttpSession) csrfResult.getRequest().getSession(false);
        MvcResult login = mvc.perform(post("/api/auth/staff/login").session(session)
                        .header("X-XSRF-TOKEN", token).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "manager.user",
                                "password", "AtLeast12Chars!"))))
                .andExpect(status().isOk()).andReturn();
        JsonNode body = json.readTree(login.getResponse().getContentAsString());
        assertEquals("MANAGER", body.get("role").asText());
        return new ManagerSession((MockHttpSession) login.getRequest().getSession(false), token);
    }

    private record ManagerSession(MockHttpSession session, String csrf) {}
}
