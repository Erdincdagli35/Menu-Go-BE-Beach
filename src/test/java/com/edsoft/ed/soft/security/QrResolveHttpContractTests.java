package com.edsoft.ed.soft.security;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SEC-02 evidence over a real embedded Tomcat (MockMvc skips the container ERROR dispatch):
 * what an anonymous browser actually receives for an invalid / rotated QR token on the resolve endpoint.
 * Isolated H2 database; no real token, secret or Railway resource is used.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:secaudithttp;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.security.admin.username=admin",
        "app.security.admin.password=AuditOnlyTestPassword-123!",
        "app.cors.allowed-origins=http://localhost:4200",
        "server.servlet.session.cookie.secure=false"
})
class QrResolveHttpContractTests {
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> get(String pathAndQuery) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + pathAndQuery)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void invalidQrTokenOnResolveIsNeverA2xxAndLeaksNoInternals() throws Exception {
        HttpResponse<String> r = get("/api/public/locations/resolve?token=does-not-exist");
        System.out.println("SEC-02 observed status for invalid QR token on resolve: " + r.statusCode());
        assertTrue(r.statusCode() >= 400, "invalid token must not succeed");
        assertFalse(r.body().contains("OrderException") || r.body().contains("at com.edsoft"), "no internals in body");
    }

    /** Desired contract: an invalid QR token is a 404, not a server error. Fails today (SEC-02); enable with the fix. */
    @Test
    @org.junit.jupiter.api.Disabled("SEC-02: LocationController has no handler for OrderException, so invalid token -> 500")
    void invalidQrTokenOnResolveIs404() throws Exception {
        assertEquals(404, get("/api/public/locations/resolve?token=does-not-exist").statusCode());
    }
}
