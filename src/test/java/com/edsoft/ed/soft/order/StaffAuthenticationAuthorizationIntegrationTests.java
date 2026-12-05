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

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:staffauth;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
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
class StaffAuthenticationAuthorizationIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired LocationService locations;
    @Autowired StaffManagementService staffManagement;

    private OrderDtos.LocationCreatedResponse location;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM staff_user_location_roles");
        jdbc.update("DELETE FROM staff_users");
        location = locations.create("AUTH-TEST-" + System.nanoTime(), "UMBRELLA");
    }

    @Test
    void kitchenStaffCanReadOnlyTheirOwnStationAndCannotWriteBarTasks() throws Exception {
        createStaff("kitchen.user", "KITCHEN");
        StaffSession session = loginStaff("kitchen.user");

        mvc.perform(get("/api/auth/me").session(session.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("KITCHEN"))
                .andExpect(jsonPath("$.locationId").value(location.id()));

        mvc.perform(get("/api/orders/preparation").session(session.session()).param("station", "KITCHEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        mvc.perform(get("/api/orders/preparation").session(session.session()).param("station", "BAR"))
                .andExpect(status().isForbidden());

        mvc.perform(put("/api/orders/999/preparation/BAR/status").session(session.session())
                        .header("X-XSRF-TOKEN", session.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PREPARING\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerCanReadBothStationQueuesButWaiterCannotOpenPreparationQueue() throws Exception {
        createStaff("manager.user", "MANAGER");
        StaffSession manager = loginStaff("manager.user");
        mvc.perform(get("/api/orders/preparation").session(manager.session()).param("station", "BAR"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/orders/preparation").session(manager.session()).param("station", "KITCHEN"))
                .andExpect(status().isOk());

        createStaff("waiter.user", "WAITER");
        StaffSession waiter = loginStaff("waiter.user");
        mvc.perform(get("/api/orders/preparation").session(waiter.session()).param("station", "KITCHEN"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/orders").session(waiter.session()))
                .andExpect(status().isOk());
        mvc.perform(put("/api/orders/999/status").session(waiter.session())
                        .header("X-XSRF-TOKEN", waiter.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void staffLoginDoesNotRequireLocationAndSameRoleAssignmentsAcrossLocationsResolveOneRole() throws Exception {
        long staffId = createStaff("global.kitchen", "KITCHEN");
        OrderDtos.LocationCreatedResponse other = locations.create("AUTH-OTHER-" + System.nanoTime(), "UMBRELLA");
        jdbc.update("INSERT INTO staff_user_location_roles (staff_user_id, location_id, role) VALUES (?, ?, ?)",
                staffId, other.id(), "KITCHEN");

        StaffSession session = loginStaff("global.kitchen");
        mvc.perform(get("/api/auth/me").session(session.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("KITCHEN"))
                .andExpect(jsonPath("$.locationId").value(location.id()));

        mvc.perform(get("/api/orders/preparation").session(session.session()).param("station", "KITCHEN"))
                .andExpect(status().isOk());
    }

    @Test
    void everyStaffRoleCanReadItsServerScopedNotificationInbox() throws Exception {
        for (String role : new String[]{"MANAGER", "WAITER", "KITCHEN", "BAR"}) {
            String username = "notification." + role.toLowerCase();
            createStaff(username, role);
            StaffSession session = loginStaff(username);
            mvc.perform(get("/api/admin/notifications").session(session.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").isArray())
                    .andExpect(jsonPath("$.unreadCount").value(0));
        }
    }

    @Test
    void inactiveStaffCannotCreateAnAuthenticatedSession() throws Exception {
        long staffId = createStaff("inactive.user", "BAR");
        jdbc.update("UPDATE staff_users SET active = FALSE WHERE id = ?", staffId);
        StaffSession csrf = csrfSession();
        mvc.perform(post("/api/auth/staff/login").session(csrf.session())
                        .header("X-XSRF-TOKEN", csrf.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"inactive.user\",\"password\":\"AtLeast12Chars!\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.authenticated").value(false));
    }

    private long createStaff(String username, String role) {
        StaffManagementDtos.StaffResponse created = staffManagement.create(
                new StaffManagementDtos.CreateStaffRequest(username, "AtLeast12Chars!",
                        "Test " + role, location.id(), role));
        return created.id();
    }

    private StaffSession loginStaff(String username) throws Exception {
        StaffSession csrf = csrfSession();
        MvcResult result = mvc.perform(post("/api/auth/staff/login").session(csrf.session())
                        .header("X-XSRF-TOKEN", csrf.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"AtLeast12Chars!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andReturn();
        MockHttpSession authenticated = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(authenticated);
        return new StaffSession(authenticated, csrf.csrfToken());
    }

    private StaffSession csrfSession() throws Exception {
        MvcResult result = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
        JsonNode body = json.readTree(result.getResponse().getContentAsString());
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session);
        return new StaffSession(session, body.get("token").asText());
    }

    private record StaffSession(MockHttpSession session, String csrfToken) {}
}
