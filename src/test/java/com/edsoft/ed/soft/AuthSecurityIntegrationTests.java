package com.edsoft.ed.soft;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:menugo;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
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
                .andExpect(cookie().exists("JSESSIONID"))
                .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();
        org.junit.jupiter.api.Assertions.assertNotNull(result.getResponse().getCookie("JSESSIONID"));
    }

    @Test
    void adminLoginCreatesSessionAndAllowsProtectedMutation() throws Exception {
        CsrfSession csrf = obtainCsrf();
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .cookie(csrf.sessionCookie())
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"StrongTestPassword123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andReturn();

        Cookie session = login.getResponse().getCookie("JSESSIONID");
        org.junit.jupiter.api.Assertions.assertNotNull(session);

        mockMvc.perform(post("/api/menu/create")
                        .cookie(session)
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"price\":10.0,\"beachCategory\":\"HotDrinks\",\"translations\":[{\"lang\":\"TR\",\"name\":\"Test\",\"description\":\"Desc\"}]}"))
                .andExpect(status().isOk());
    }

    @Test
    void unauthenticatedMutationIsRejectedEvenWithValidCsrfToken() throws Exception {
        CsrfSession csrf = obtainCsrf();
        mockMvc.perform(post("/api/menu/create")
                        .cookie(csrf.sessionCookie())
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void authenticatedMutationWithoutCsrfTokenIsRejected() throws Exception {
        CsrfSession csrf = obtainCsrf();
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .cookie(csrf.sessionCookie())
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"StrongTestPassword123!\"}"))
                .andExpect(status().isOk())
                .andReturn();

        mockMvc.perform(post("/api/menu/create")
                        .cookie(login.getResponse().getCookie("JSESSIONID"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidAdminCredentialsAreRejected() throws Exception {
        CsrfSession csrf = obtainCsrf();
        mockMvc.perform(post("/api/auth/login")
                        .cookie(csrf.sessionCookie())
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

    private CsrfSession obtainCsrf() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return new CsrfSession(result.getResponse().getCookie("JSESSIONID"),
                body.get("token").asText());
    }

    private record CsrfSession(Cookie sessionCookie, String token) {
    }
}
