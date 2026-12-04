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
    @Autowired LocationService locations;
    @Autowired StaffManagementService staffManagement;

    private OrderDtos.LocationCreatedResponse ownLocation;
    private OrderDtos.LocationCreatedResponse otherLocation;
    private ManagerSession manager;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.update("DELETE FROM staff_user_location_roles");
        jdbc.update("DELETE FROM staff_users");
        ownLocation = locations.create("MANAGER-OWN-" + System.nanoTime(), "UMBRELLA");
        otherLocation = locations.create("MANAGER-OTHER-" + System.nanoTime(), "UMBRELLA");
        staffManagement.create(new StaffManagementDtos.CreateStaffRequest(
                "manager.user", "AtLeast12Chars!", "Location Manager", ownLocation.id(), "MANAGER"));
        staffManagement.create(new StaffManagementDtos.CreateStaffRequest(
                "own.waiter", "AtLeast12Chars!", "Own Waiter", ownLocation.id(), "WAITER"));
        staffManagement.create(new StaffManagementDtos.CreateStaffRequest(
                "other.waiter", "AtLeast12Chars!", "Other Waiter", otherLocation.id(), "WAITER"));
        manager = loginManager();
    }

    @Test
    void managerCanListOnlyOwnLocationStaff() throws Exception {
        mvc.perform(get("/api/admin/staff").param("locationId", ownLocation.id().toString())
                        .session(manager.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mvc.perform(get("/api/admin/staff").param("locationId", otherLocation.id().toString())
                        .session(manager.session()))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerCanCreateStaffOnlyInOwnLocation() throws Exception {
        mvc.perform(post("/api/admin/staff").session(manager.session()).header("X-XSRF-TOKEN", manager.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("own.new", ownLocation.id())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.locationId").value(ownLocation.id()));

        mvc.perform(post("/api/admin/staff").session(manager.session()).header("X-XSRF-TOKEN", manager.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("foreign.new", otherLocation.id())))
                .andExpect(status().isForbidden());
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM staff_users WHERE username = 'foreign.new'", Integer.class));
    }

    @Test
    void managerCanChangeRoleOnlyForExistingAssignmentInOwnLocation() throws Exception {
        long ownStaffId = staffId("own.waiter");
        long otherStaffId = staffId("other.waiter");

        mvc.perform(put("/api/admin/staff/" + ownStaffId + "/locations/" + ownLocation.id() + "/role")
                        .session(manager.session()).header("X-XSRF-TOKEN", manager.csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"KITCHEN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("KITCHEN"));

        mvc.perform(put("/api/admin/staff/" + otherStaffId + "/locations/" + otherLocation.id() + "/role")
                        .session(manager.session()).header("X-XSRF-TOKEN", manager.csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"BAR\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerCannotCreateOrPromoteAnotherManager() throws Exception {
        mvc.perform(post("/api/admin/staff").session(manager.session()).header("X-XSRF-TOKEN", manager.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "new.manager",
                                "password", "AtLeast12Chars!", "displayName", "New Manager",
                                "locationId", ownLocation.id(), "role", "MANAGER"))))
                .andExpect(status().isForbidden());

        long ownStaffId = staffId("own.waiter");
        mvc.perform(put("/api/admin/staff/" + ownStaffId + "/locations/" + ownLocation.id() + "/role")
                        .session(manager.session()).header("X-XSRF-TOKEN", manager.csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"MANAGER\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerCannotGloballyEditOrDeactivateStaffIdentity() throws Exception {
        long ownStaffId = staffId("own.waiter");
        mvc.perform(put("/api/admin/staff/" + ownStaffId).session(manager.session())
                        .header("X-XSRF-TOKEN", manager.csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Changed\",\"active\":true}"))
                .andExpect(status().isForbidden());

        mvc.perform(delete("/api/admin/staff/" + ownStaffId).session(manager.session())
                        .header("X-XSRF-TOKEN", manager.csrf()))
                .andExpect(status().isForbidden());
    }

    private long staffId(String username) {
        return jdbc.queryForObject("SELECT id FROM staff_users WHERE username = ?", Long.class, username);
    }

    private String createBody(String username, Long locationId) throws Exception {
        return json.writeValueAsString(Map.of("username", username, "password", "AtLeast12Chars!",
                "displayName", "New Staff", "locationId", locationId, "role", "WAITER"));
    }

    private ManagerSession loginManager() throws Exception {
        MvcResult csrfResult = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
        String token = json.readTree(csrfResult.getResponse().getContentAsString()).get("token").asText();
        MockHttpSession session = (MockHttpSession) csrfResult.getRequest().getSession(false);
        MvcResult login = mvc.perform(post("/api/auth/staff/login").session(session)
                        .header("X-XSRF-TOKEN", token).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "manager.user",
                                "password", "AtLeast12Chars!", "locationId", ownLocation.id()))))
                .andExpect(status().isOk()).andReturn();
        JsonNode body = json.readTree(login.getResponse().getContentAsString());
        assertEquals("MANAGER", body.get("role").asText());
        return new ManagerSession((MockHttpSession) login.getRequest().getSession(false), token);
    }

    private record ManagerSession(MockHttpSession session, String csrf) {}
}
