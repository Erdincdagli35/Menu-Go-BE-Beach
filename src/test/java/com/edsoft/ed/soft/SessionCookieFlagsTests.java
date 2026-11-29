package com.edsoft.ed.soft;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the cookie attributes a real servlet container emits with the production defaults from application.yml
 * (SESSION_COOKIE_SECURE / SESSION_COOKIE_SAME_SITE are deliberately NOT overridden here).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:menugo-cookies;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.security.admin.username=test-admin",
        "app.security.admin.password=TestOnlyPassword123!",
        "app.cors.allowed-origins=http://localhost:4200"
})
class SessionCookieFlagsTests {

    @Autowired
    private TestRestTemplate rest;

    @Test
    void sessionCookieIsHttpOnlySecureAndSameSiteNoneByDefault() {
        ResponseEntity<String> response = rest.getForEntity("/api/auth/csrf", String.class);
        List<String> cookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertTrue(cookies != null && !cookies.isEmpty(), "csrf endpoint should set the session cookie");
        String session = cookies.stream().filter(c -> c.startsWith("JSESSIONID=")).findFirst().orElseThrow();
        assertTrue(session.contains("HttpOnly"), session.replaceAll("=[^;]*", "=<redacted>"));
        assertTrue(session.contains("Secure"), "Secure flag missing");
        assertTrue(session.contains("SameSite=None"), "SameSite=None expected for the cross-site admin frontend");
        assertTrue(session.contains("Path=/"), "Path attribute missing");
        assertEquals(1, cookies.stream().filter(c -> c.startsWith("JSESSIONID=")).count());
    }
}
