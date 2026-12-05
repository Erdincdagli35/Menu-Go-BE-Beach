package com.edsoft.ed.soft;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:menugo;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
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
class AuthSecurityIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void csrfEndpointIssuesSessionBackedToken() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        assertNotNull(result.getRequest().getSession(false),
                "CSRF endpoint should create an HTTP session");
    }

    @Test
    void adminLoginCreatesSessionAndAllowsProtectedMutation() throws Exception {
        CsrfSession csrf = obtainCsrf();
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .session(csrf.session())
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"StrongTestPassword123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andReturn();

        MockHttpSession authenticatedSession =
                (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(authenticatedSession, "Successful login should retain an HTTP session");

        mockMvc.perform(post("/api/menu/create")
                        .session(authenticatedSession)
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"price\":10.0,\"beachCategory\":\"HotDrinks\",\"translations\":[{\"lang\":\"TR\",\"name\":\"Test\",\"description\":\"Desc\"}]}"))
                .andExpect(status().isOk());
    }

    @Test
    void unauthenticatedMutationIsRejectedEvenWithValidCsrfToken() throws Exception {
        CsrfSession csrf = obtainCsrf();
        mockMvc.perform(post("/api/menu/create")
                        .session(csrf.session())
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void authenticatedMutationWithoutCsrfTokenIsRejected() throws Exception {
        CsrfSession csrf = obtainCsrf();
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .session(csrf.session())
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"StrongTestPassword123!\"}"))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession authenticatedSession =
                (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(authenticatedSession);

        mockMvc.perform(post("/api/menu/create")
                        .session(authenticatedSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidAdminCredentialsAreRejected() throws Exception {
        CsrfSession csrf = obtainCsrf();
        mockMvc.perform(post("/api/auth/login")
                        .session(csrf.session())
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.authenticated").value(false));
    }

    @Test
    void corsAllowsConfiguredOriginWithCredentialsButNotUnknownOrigin() throws Exception {
        mockMvc.perform(options("/api/menu/create")
                        .header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));

        mockMvc.perform(options("/api/menu/create")
                        .header("Origin", "https://attacker.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void logoutInvalidatesSessionAndRequiresCsrf() throws Exception {
        CsrfSession csrf = obtainCsrf();
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .session(csrf.session())
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"StrongTestPassword123!\"}"))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(session);

        // Logout without the CSRF token is refused and the session stays usable.
        mockMvc.perform(post("/api/auth/logout").session(session)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/orders").session(session)).andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/logout").session(session).header("X-XSRF-TOKEN", csrf.token()))
                .andExpect(status().isNoContent());
        org.junit.jupiter.api.Assertions.assertTrue(session.isInvalid(), "logout must invalidate the HTTP session");
        mockMvc.perform(get("/api/orders").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void anonymousAndCsrfOnlyCallsCannotUpdateOrDeleteMenuItems() throws Exception {
        CsrfSession csrf = obtainCsrf();
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/menu/1")
                        .session(csrf.session()).header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/menu/1")
                        .session(csrf.session()).header("X-XSRF-TOKEN", csrf.token()))
                .andExpect(status().isForbidden());
    }

    @Test
    void sessionIdChangesOnLogin() throws Exception {
        CsrfSession csrf = obtainCsrf();
        String before = csrf.session().getId();
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .session(csrf.session())
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"StrongTestPassword123!\"}"))
                .andExpect(status().isOk())
                .andReturn();
        org.junit.jupiter.api.Assertions.assertNotEquals(before, login.getRequest().getSession(false).getId(),
                "session id must be rotated on login (session fixation)");
    }

    private CsrfSession obtainCsrf() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session, "CSRF endpoint should create an HTTP session");
        return new CsrfSession(session, body.get("token").asText());
    }

    private record CsrfSession(MockHttpSession session, String token) {
    }
}
