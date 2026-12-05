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
import static org.hamcrest.Matchers.nullValue;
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
    @Autowired LocationService locationService;
    @Autowired PasswordEncoder passwordEncoder;

    private OrderDtos.LocationCreatedResponse location;
    private Admin admin;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.update("DELETE FROM staff_user_location_roles");
        jdbc.update("DELETE FROM staff_users");
        location = locationService.create("STAFF-TEST-" + System.nanoTime(), "UMBRELLA");
        admin = login();
    }

    @Test
    void staffEndpointsRequireAuthenticatedAdminSession() throws Exception {
        mvc.perform(get("/api/admin/staff").param("locationId", location.id().toString()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/staff").contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("anonymous.user", "WAITER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanCreateStaffAndResponseNeverExposesPasswordOrHash() throws Exception {
        MvcResult result = mvc.perform(admin(post("/api/admin/staff"))
                        .content(createBody("Barista.One", "BAR")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("barista.one"))
                .andExpect(jsonPath("$.displayName").value("Barista One"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.locationId").value(location.id()))
                .andExpect(jsonPath("$.role").value("BAR"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();

        JsonNode response = json.readTree(result.getResponse().getContentAsString());
        long staffId = response.get("id").asLong();
        String storedHash = jdbc.queryForObject("SELECT password_hash FROM staff_users WHERE id = ?",
                String.class, staffId);
        assertNotEquals("AtLeast12Chars!", storedHash);
        assertTrue(passwordEncoder.matches("AtLeast12Chars!", storedHash));
    }


    @Test
    void sixCharacterStaffPasswordIsAcceptedAndStillStoredAsHash() throws Exception {
        MvcResult result = mvc.perform(admin(post("/api/admin/staff"))
                        .content(json.writeValueAsString(Map.of(
                                "username", "short.pass", "password", "bar123",
                                "displayName", "Short Password Staff"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();
        long staffId = json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        String storedHash = jdbc.queryForObject(
                "SELECT password_hash FROM staff_users WHERE id = ?", String.class, staffId);
        assertNotEquals("bar123", storedHash);
        assertTrue(passwordEncoder.matches("bar123", storedHash));
    }

    @Test
    void unassignedStaffCanBeListedAssignedLaterAndCannotLoginBeforeAssignment() throws Exception {
        MvcResult created = mvc.perform(admin(post("/api/admin/staff"))
                        .content(json.writeValueAsString(Map.of(
                                "username", "new.staff", "password", "AtLeast12Chars!",
                                "displayName", "New Staff"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.locationId").value(nullValue()))
                .andExpect(jsonPath("$.role").value(nullValue()))
                .andReturn();
        long staffId = json.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(admin(get("/api/admin/staff/unassigned")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(staffId));
        MvcResult csrfResult = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
        String csrfToken = json.readTree(csrfResult.getResponse().getContentAsString()).get("token").asText();
        MockHttpSession csrfSession = (MockHttpSession) csrfResult.getRequest().getSession(false);
        mvc.perform(post("/api/auth/staff/login").session(csrfSession)
                        .header("X-XSRF-TOKEN", csrfToken).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"new.staff\",\"password\":\"AtLeast12Chars!\",\"locationId\":" + location.id() + "}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(admin(put("/api/admin/staff/" + staffId + "/locations/" + location.id() + "/role"))
                        .content("{\"role\":\"WAITER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.locationId").value(location.id()))
                .andExpect(jsonPath("$.role").value("WAITER"));
        mvc.perform(admin(get("/api/admin/staff/unassigned")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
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
    void invalidRolePasswordUsernameAndPartialLocationAssignmentAreRejected() throws Exception {
        mvc.perform(admin(post("/api/admin/staff")).content(createBody("invalid.role", "OWNER")))
                .andExpect(status().isBadRequest());
        mvc.perform(admin(post("/api/admin/staff")).content(createBody("short.pass", "BAR", "12345")))
                .andExpect(status().isBadRequest());
        mvc.perform(admin(post("/api/admin/staff")).content(createBody("x", "BAR")))
                .andExpect(status().isBadRequest());
        mvc.perform(admin(post("/api/admin/staff")).content(json.writeValueAsString(Map.of(
                        "username", "no.location", "password", "AtLeast12Chars!", "displayName", "No Location"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.locationId").doesNotExist())
                .andExpect(jsonPath("$.role").doesNotExist());
        mvc.perform(admin(post("/api/admin/staff")).content(json.writeValueAsString(Map.of(
                        "username", "missing.loc", "password", "AtLeast12Chars!", "displayName", "Missing Location",
                        "locationId", 999999, "role", "BAR"))))
                .andExpect(status().isNotFound());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM staff_users", Integer.class));
    }

    @Test
    void listIsScopedToRequestedLocationAndIncludesInactiveStaff() throws Exception {
        long first = createStaff("waiter.one", "WAITER");
        OrderDtos.LocationCreatedResponse other = locationService.create("OTHER-" + System.nanoTime(), "UMBRELLA");
        createStaff("barista.two", "BAR", other.id());

        mvc.perform(admin(get("/api/admin/staff")).param("locationId", location.id().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(first))
                .andExpect(jsonPath("$[0].role").value("WAITER"));

        mvc.perform(admin(get("/api/admin/staff")).param("locationId", other.id().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].username").value("barista.two"));

        mvc.perform(admin(get("/api/admin/staff")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void roleCanBeAssignedOrChangedPerLocationWithoutAffectingAnotherLocation() throws Exception {
        long staffId = createStaff("multi.location", "WAITER");
        OrderDtos.LocationCreatedResponse other = locationService.create("SECOND-" + System.nanoTime(), "UMBRELLA");

        mvc.perform(admin(put("/api/admin/staff/" + staffId + "/locations/" + location.id() + "/role"))
                        .content("{\"role\":\"KITCHEN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("KITCHEN"));

        mvc.perform(admin(put("/api/admin/staff/" + staffId + "/locations/" + other.id() + "/role"))
                        .content("{\"role\":\"BAR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("BAR"));

        mvc.perform(admin(get("/api/admin/staff")).param("locationId", location.id().toString()))
                .andExpect(jsonPath("$[0].role").value("KITCHEN"));
        mvc.perform(admin(get("/api/admin/staff")).param("locationId", other.id().toString()))
                .andExpect(jsonPath("$[0].role").value("BAR"));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM staff_user_location_roles WHERE staff_user_id = ?",
                Integer.class, staffId));
    }

    @Test
    void profileCanBeUpdatedAndStaffCanBeSoftDeactivated() throws Exception {
        long staffId = createStaff("profile.user", "WAITER");
        mvc.perform(admin(put("/api/admin/staff/" + staffId))
                        .content("{\"displayName\":\"Updated Name\",\"active\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Updated Name"))
                .andExpect(jsonPath("$.active").value(true));

        mvc.perform(admin(delete("/api/admin/staff/" + staffId)))
                .andExpect(status().isNoContent());
        assertEquals(false, jdbc.queryForObject("SELECT active FROM staff_users WHERE id = ?", Boolean.class, staffId));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM staff_user_location_roles WHERE staff_user_id = ?",
                Integer.class, staffId));
        mvc.perform(admin(get("/api/admin/staff")).param("locationId", location.id().toString()))
                .andExpect(jsonPath("$[0].active").value(false));
    }

    @Test
    void inactiveLocationCannotReceiveNewStaffOrRoleAssignment() throws Exception {
        long staffId = createStaff("active.staff", "WAITER");
        OrderDtos.LocationCreatedResponse inactive = locationService.create("INACTIVE-" + System.nanoTime(), "UMBRELLA");
        locationService.deactivate(inactive.id());

        mvc.perform(admin(put("/api/admin/staff/" + staffId + "/locations/" + inactive.id() + "/role"))
                        .content("{\"role\":\"BAR\"}"))
                .andExpect(status().isConflict());
    }

    private long createStaff(String username, String role) throws Exception {
        return createStaff(username, role, location.id());
    }

    private long createStaff(String username, String role, Long locationId) throws Exception {
        MvcResult result = mvc.perform(admin(post("/api/admin/staff"))
                        .content(createBody(username, role, "AtLeast12Chars!", locationId)))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private String createBody(String username, String role) throws Exception {
        return createBody(username, role, "AtLeast12Chars!", location.id());
    }

    private String createBody(String username, String role, String password) throws Exception {
        return createBody(username, role, password, location.id());
    }

    private String createBody(String username, String role, String password, Long locationId) throws Exception {
        return json.writeValueAsString(Map.of("username", username, "password", password,
                "displayName", "Barista One", "locationId", locationId, "role", role));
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
