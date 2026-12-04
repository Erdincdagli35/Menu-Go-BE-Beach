package com.edsoft.ed.soft.order;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * SEC-02 regression coverage over embedded Tomcat, including the container ERROR dispatch.
 * Uses only synthetic H2 locations and QR tokens; no Railway resource or live QR is involved.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:qrresolvehttp;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.security.admin.username=admin",
        "app.security.admin.password=QrResolveHttpTestPassword-123!",
        "app.cors.allowed-origins=http://localhost:4200",
        "server.servlet.session.cookie.secure=false"
})
class QrResolveHttpRegressionTests {
    @LocalServerPort
    int port;

    @Autowired
    LocationService locationService;

    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> get(String pathAndQuery) throws Exception {
        return client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + pathAndQuery)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void unknownQrReturnsStructured404OverRealHttp() throws Exception {
        HttpResponse<String> response = get("/api/public/locations/resolve?token=does-not-exist");

        assertEquals(404, response.statusCode(), response.body());
        assertFalse(response.body().contains("OrderException"));
        assertFalse(response.body().contains("at com.edsoft"));
        assertFalse(response.body().contains("org.hibernate"));
    }

    @Test
    void rotatedQrReturns404AndCurrentQrStillResolvesOverRealHttp() throws Exception {
        OrderDtos.LocationCreatedResponse first = locationService.create("HTTP-TEST-U01", "UMBRELLA");
        OrderDtos.LocationCreatedResponse rotated = locationService.rotate(first.id());

        HttpResponse<String> oldQr = get("/api/public/locations/resolve?token=" + first.qrToken());
        assertEquals(404, oldQr.statusCode(), oldQr.body());

        HttpResponse<String> currentQr = get("/api/public/locations/resolve?token=" + rotated.qrToken());
        assertEquals(200, currentQr.statusCode(), currentQr.body());
        assertFalse(currentQr.body().contains(rotated.qrToken()));
    }
}
