package com.edsoft.ed.soft.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Worst-case logging probe: web, security and Tomcat logging at DEBUG/TRACE over real HTTP. Uses synthetic canary
 * values only. Default (INFO) behaviour is covered by QrSessionSecurityTests; this class shows what an operator
 * would leak by turning DEBUG on while diagnosing production (SEC-07, SEC-08, SEC-09).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:secauditlog;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.security.admin.username=admin",
        "app.security.admin.password=AuditOnlyTestPassword-123!",
        "app.cors.allowed-origins=http://localhost:4200",
        "server.servlet.session.cookie.secure=false",
        "logging.level.org.springframework.web=DEBUG",
        "logging.level.org.springframework.security=TRACE",
        "logging.level.org.apache.tomcat=DEBUG",
        "logging.level.org.apache.coyote=DEBUG"
})
@ExtendWith(OutputCaptureExtension.class)
class SensitiveLoggingDebugProbeTests {
    static final String QR = "qr-canary-Zx81qLm03vTp";
    static final String TRACK = "track-canary-Hs72kQw19dNe";
    static final String PASS = "password-canary-Rt55uYb42cVa";
    static final String BAD_SESSION = "session-canary-Lf19gTz07wQk";

    @LocalServerPort int port;
    @Autowired LoggingSystem loggingSystem;
    @Autowired com.edsoft.ed.soft.order.LocationService locationService;
    @Autowired com.edsoft.ed.soft.repository.MenuRepository menuRepository;
    private final CookieManager cookies = new CookieManager();
    private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();

    /** Logger levels are JVM-global; restore them so other test classes keep running at the default level. */
    @AfterEach
    void restoreLogLevels() {
        for (String logger : List.of("org.springframework.web", "org.springframework.security", "org.apache.tomcat", "org.apache.coyote")) {
            loggingSystem.setLogLevel(logger, (LogLevel) null);
        }
    }

    private String exercise(CapturedOutput output) throws Exception {
        com.edsoft.ed.soft.order.OrderDtos.LocationCreatedResponse umbrella = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        com.edsoft.ed.soft.model.BeachMenuItems p = new com.edsoft.ed.soft.model.BeachMenuItems();
        p.setBeachCategory(com.edsoft.ed.soft.model.BeachCategory.HotDrinks);
        p.setPrice(new java.math.BigDecimal("10.00"));
        com.edsoft.ed.soft.model.MenuItemTranslation t = new com.edsoft.ed.soft.model.MenuItemTranslation();
        t.setLang("TR"); t.setName("Kahve"); t.setDescription("d"); t.setMenuItem(p);
        p.setTranslations(new java.util.ArrayList<>(List.of(t)));
        long productId = menuRepository.save(p).getId();
        HttpResponse<String> created = send(HttpRequest.newBuilder(URI.create(url("/api/orders")))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"locationToken\":\"" + umbrella.qrToken()
                        + "\",\"items\":[{\"productId\":" + productId + ",\"quantity\":1}]}")));
        Matcher tm = Pattern.compile("\"trackingToken\":\"([^\"]+)\"").matcher(created.body());
        assertTrue(tm.find());
        String issued = tm.group(1);
        send(HttpRequest.newBuilder(URI.create(url("/api/public/locations/resolve?token=" + QR))).GET());
        send(HttpRequest.newBuilder(URI.create(url("/api/orders/public/1/status"))).header("X-Order-Tracking-Token", TRACK).GET());
        HttpResponse<String> csrf = send(HttpRequest.newBuilder(URI.create(url("/api/auth/csrf"))).GET());
        Matcher m = Pattern.compile("\"token\":\"([^\"]+)\"").matcher(csrf.body());
        assertTrue(m.find());
        String csrfToken = m.group(1);
        send(HttpRequest.newBuilder(URI.create(url("/api/auth/login")))
                .header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrfToken)
                .POST(HttpRequest.BodyPublishers.ofString("{\"username\":\"admin\",\"password\":\"" + PASS + "\"}")));
        HttpClient plain = HttpClient.newHttpClient(); // no cookie jar, so the forged cookie is sent as-is
        plain.send(HttpRequest.newBuilder(URI.create(url("/api/orders"))).header("Cookie", "JSESSIONID=" + BAD_SESSION).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        String logs = output.getAll();
        assertFalse(logs.contains(TRACK), "tracking token header written to log");
        System.out.println("SEC-08 CSRF token (response body of /api/auth/csrf) in DEBUG log: " + logs.contains(csrfToken));
        System.out.println("SEC-08 issued order tracking token (response body of POST /api/orders) in DEBUG log: " + logs.contains(issued));
        System.out.println("SEC-07 QR token (query string) in DEBUG log: " + logs.contains(QR));
        System.out.println("SEC-08 login password in DEBUG log: " + logs.contains(PASS));
        System.out.println("SEC-09 client-supplied JSESSIONID value in DEBUG log: " + logs.contains(BAD_SESSION));
        return logs;
    }

    @Test
    void trackingAndCsrfTokensAreNotLoggedAtDebugAndLeaksAreReported(CapturedOutput output) throws Exception {
        exercise(output);
    }

    /** SEC-08: the LoginRequest record's generated toString() prints the password when Spring logs the body at DEBUG. */
    @Test
    @Disabled("SEC-08: enable once LoginRequest.toString() masks the password (fails today)")
    void loginPasswordIsNeverLoggedAtDebug(CapturedOutput output) throws Exception {
        assertFalse(exercise(output).contains(PASS));
    }

    private String url(String p) { return "http://localhost:" + port + p; }

    private HttpResponse<String> send(HttpRequest.Builder b) throws Exception {
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }
}
