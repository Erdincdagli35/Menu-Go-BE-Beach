package com.edsoft.ed.soft.order;

import com.edsoft.ed.soft.model.BeachCategory;
import com.edsoft.ed.soft.model.BeachMenuItems;
import com.edsoft.ed.soft.model.MenuItemTranslation;
import com.edsoft.ed.soft.repository.MenuRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

/**
 * Real embedded Tomcat (MockMvc does not perform the container ERROR dispatch that caused the reported 403)
 * against a database whose customer_orders.table_code is still NOT NULL, like the deployed Railway Postgres.
 * Subclasses decide how the legacy schema gets there and whether Flyway runs.
 */
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=update",
        "app.orders.require-customer-session=false", // these tests exercise the legacy schema, not session binding
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.security.admin.username=admin",
        "app.security.admin.password=StrongTestPassword123!",
        "app.cors.allowed-origins=https://terasotelmenugo-beach-test.up.railway.app",
        "server.servlet.session.cookie.secure=false"
})
abstract class LegacySchemaTestSupport {
    @LocalServerPort int port;
    @Autowired MenuRepository menuRepository;
    @Autowired LocationService locationService;
    @Autowired CustomerSessionService customerSessionService;
    private final HttpClient client = HttpClient.newHttpClient();

    long product() {
        BeachMenuItems p = new BeachMenuItems();
        p.setBeachCategory(BeachCategory.HotDrinks);
        p.setPrice(new BigDecimal("12.50"));
        p.setOutOfStock(false);
        MenuItemTranslation t = new MenuItemTranslation();
        t.setLang("TR"); t.setName("Kahve"); t.setDescription("d"); t.setMenuItem(p);
        p.setTranslations(new ArrayList<>(List.of(t)));
        return menuRepository.save(p).getId();
    }

    /** Real HTTP order request authenticated by a synthetic QR-derived customer session. */
    HttpResponse<String> authenticatedPost(long productId) throws Exception {
        OrderDtos.LocationCreatedResponse location = locationService.create("LEGACY-SCHEMA-TEST", "UMBRELLA");
        String session = customerSessionService.create(location.qrToken()).sessionToken();
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders"))
                .header("Content-Type", "application/json")
                .header("Origin", "https://terasotelmenugo-beach-test.up.railway.app")
                .header("X-Customer-Session", session)
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"items\":[{\"productId\":" + productId + ",\"quantity\":1]}]}"))
                .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString());
    }
}
