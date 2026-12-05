package com.edsoft.ed.soft.order;

import com.edsoft.ed.soft.model.BeachCategory;
import com.edsoft.ed.soft.model.BeachMenuItems;
import com.edsoft.ed.soft.model.MenuItemTranslation;
import com.edsoft.ed.soft.repository.MenuRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Default settings (customer session REQUIRED): the order's umbrella comes only from the verified QR session. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:sessionbinding;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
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
class OrderSessionBindingTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MenuRepository menuRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired LocationService locationService;
    @Autowired CustomerSessionRepository sessionRepository;

    Long coffeeId;
    Long soldOutId;
    OrderDtos.LocationCreatedResponse u1;
    OrderDtos.LocationCreatedResponse u2;

    @BeforeEach
    void seed() {
        orderRepository.deleteAll();
        sessionRepository.deleteAll();
        coffeeId = product("Kahve", "12.50", false);
        soldOutId = product("Bitti", "5.00", true);
        u1 = locationService.create("TEST-U01", "UMBRELLA");
        u2 = locationService.create("TEST-U02", "UMBRELLA");
    }

    private Long product(String name, String price, boolean outOfStock) {
        BeachMenuItems p = new BeachMenuItems();
        p.setBeachCategory(BeachCategory.HotDrinks);
        p.setPrice(new BigDecimal(price));
        p.setOutOfStock(outOfStock);
        MenuItemTranslation t = new MenuItemTranslation();
        t.setLang("TR"); t.setName(name); t.setDescription("d"); t.setMenuItem(p);
        p.setTranslations(new ArrayList<>(List.of(t)));
        return menuRepository.save(p).getId();
    }

    private String sessionFor(String qrToken) throws Exception {
        MvcResult r = mvc.perform(post("/api/public/customer-sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + qrToken + "\"}"))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("sessionToken").asText();
    }

    private String cart(long productId, int qty) {
        return "{\"items\":[{\"productId\":" + productId + ",\"quantity\":" + qty + "}]}";
    }

    private MvcResult order(String session, String body) throws Exception {
        var b = post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(body);
        if (session != null) b = b.header("X-Customer-Session", session);
        return mvc.perform(b).andReturn();
    }

    @Test
    void sessionIsCreatedFromValidQrAndResolvesToItsOwnUmbrellaOnly() throws Exception {
        mvc.perform(post("/api/public/customer-sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + u1.qrToken() + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sessionToken").isNotEmpty())
                .andExpect(jsonPath("$.location.displayName").value("TEST-U01"))
                .andExpect(jsonPath("$.location.id").value(u1.id()));
    }

    @Test
    void sessionTokenIsDistinctFromQrTokenAndStoredOnlyAsHash() throws Exception {
        String session = sessionFor(u1.qrToken());
        assertNotEquals(u1.qrToken(), session);
        assertTrue(sessionRepository.findAll().stream().noneMatch(s -> s.getTokenHash().equals(session)));
        assertTrue(sessionRepository.findByTokenHashAndRevokedAtIsNull(OrderTokenSupport.hash(session)).isPresent());
    }

    @Test
    void invalidMissingAndOversizedQrTokensCannotCreateSession() throws Exception {
        for (String body : new String[]{"{\"qrToken\":\"nope\"}", "{}", "{\"qrToken\":\"\"}",
                "{\"qrToken\":\"" + "x".repeat(129) + "\"}"}) {
            mvc.perform(post("/api/public/customer-sessions").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isNotFound());
        }
        mvc.perform(post("/api/public/customer-sessions")).andExpect(status().isNotFound());
        assertEquals(0, sessionRepository.count());
    }

    @Test
    void orderRequiresCustomerSession() throws Exception {
        assertEquals(401, order(null, cart(coffeeId, 1)).getResponse().getStatus());
        assertEquals(401, order("unknown-token", cart(coffeeId, 1)).getResponse().getStatus());
        assertEquals(401, order("  ", cart(coffeeId, 1)).getResponse().getStatus());
        assertEquals(401, order("x".repeat(129), cart(coffeeId, 1)).getResponse().getStatus());
        // authorization is checked before the cart: an anonymous caller learns nothing about products
        assertEquals(401, order(null, "{\"items\":[]}").getResponse().getStatus());
        assertEquals(0, orderRepository.count());
    }

    @Test
    void orderIsBoundToTheSessionUmbrellaAndTotalsAreServerSide() throws Exception {
        String s1 = sessionFor(u1.qrToken());
        MvcResult r = order(s1, cart(coffeeId, 3));
        assertEquals(201, r.getResponse().getStatus(), r.getResponse().getContentAsString());
        JsonNode o = json.readTree(r.getResponse().getContentAsString());
        assertEquals("TEST-U01", o.get("locationName").asText());
        assertEquals(0, new BigDecimal("37.50").compareTo(o.get("totalAmount").decimalValue()));
        assertEquals("Kahve", o.get("items").get(0).get("productName").asText());
        assertTrue(o.hasNonNull("trackingToken"));
        CustomerOrder saved = orderRepository.findAll().get(0);
        assertEquals(u1.id(), saved.getLocation().getId());
        assertNotNull(saved.getCustomerSession());
    }

    @Test
    void clientSuppliedUmbrellaPriceAndTotalAreIgnored() throws Exception {
        String s1 = sessionFor(u1.qrToken());
        String forged = "{\"locationId\":" + u2.id() + ",\"locationToken\":\"" + u2.qrToken() + "\",\"locationName\":\"TEST-U02\","
                + "\"totalAmount\":0.01,\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":2,\"unitPrice\":0.01,\"price\":0.01}]}";
        MvcResult r = order(s1, forged);
        assertEquals(201, r.getResponse().getStatus(), r.getResponse().getContentAsString());
        JsonNode o = json.readTree(r.getResponse().getContentAsString());
        assertEquals("TEST-U01", o.get("locationName").asText());
        assertEquals(0, new BigDecimal("25.00").compareTo(o.get("totalAmount").decimalValue()));
        assertEquals(u1.id(), orderRepository.findAll().get(0).getLocation().getId());
    }

    @Test
    void twoUmbrellasStayIsolatedAndTrackingTokensDoNotCross() throws Exception {
        String s1 = sessionFor(u1.qrToken());
        String s2 = sessionFor(u2.qrToken());
        JsonNode o1 = json.readTree(order(s1, cart(coffeeId, 1)).getResponse().getContentAsString());
        JsonNode o2 = json.readTree(order(s2, cart(coffeeId, 1)).getResponse().getContentAsString());
        assertEquals("TEST-U01", o1.get("locationName").asText());
        assertEquals("TEST-U02", o2.get("locationName").asText());
        mvc.perform(get("/api/orders/public/" + o1.get("id").asLong() + "/status")
                        .header("X-Order-Tracking-Token", o1.get("trackingToken").asText()))
                .andExpect(status().isOk());
        // U01's tracking capability cannot read U02's order, and a session token is not a tracking token
        mvc.perform(get("/api/orders/public/" + o2.get("id").asLong() + "/status")
                        .header("X-Order-Tracking-Token", o1.get("trackingToken").asText()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/public/" + o1.get("id").asLong() + "/status").header("X-Order-Tracking-Token", s1))
                .andExpect(status().isNotFound());
    }

    @Test
    void qrRotationRevokesExistingSessionsAndOldQrCannotStartOne() throws Exception {
        String s1 = sessionFor(u1.qrToken());
        locationService.rotate(u1.id());
        assertEquals(401, order(s1, cart(coffeeId, 1)).getResponse().getStatus());
        mvc.perform(post("/api/public/customer-sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + u1.qrToken() + "\"}"))
                .andExpect(status().isNotFound());
        assertEquals(0, orderRepository.count());
    }

    @Test
    void deactivatedUmbrellaSessionCannotOrder() throws Exception {
        String s1 = sessionFor(u1.qrToken());
        locationService.deactivate(u1.id());
        assertEquals(401, order(s1, cart(coffeeId, 1)).getResponse().getStatus());
        mvc.perform(post("/api/public/customer-sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + u1.qrToken() + "\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void cartValidationStillAppliesToSessionOrders() throws Exception {
        String s1 = sessionFor(u1.qrToken());
        assertEquals(400, order(s1, "{\"items\":[]}").getResponse().getStatus());
        assertEquals(400, order(s1, cart(coffeeId, 0)).getResponse().getStatus());
        assertEquals(400, order(s1, cart(coffeeId, 21)).getResponse().getStatus());
        assertEquals(422, order(s1, cart(soldOutId, 1)).getResponse().getStatus());
        assertEquals(422, order(s1, cart(999999L, 1)).getResponse().getStatus());
        assertEquals(0, orderRepository.count());
        assertEquals(201, order(s1, cart(coffeeId, 20)).getResponse().getStatus());
    }

    @Test
    void sessionEndpointIsAnonymousCsrfExemptAndCorsRestricted() throws Exception {
        mvc.perform(post("/api/public/customer-sessions").header("Origin", "http://localhost:4200")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"qrToken\":\"" + u1.qrToken() + "\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/public/customer-sessions").header("Origin", "https://evil.example")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"qrToken\":\"" + u1.qrToken() + "\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(options("/api/orders").header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type,x-customer-session"))
                .andExpect(status().isOk());
    }

    @Test
    void publicMenuIsReadableAnonymously() throws Exception {
        MockHttpServletResponse r = mvc.perform(get("/api/menu/beach")).andExpect(status().isOk()).andReturn().getResponse();
        assertTrue(r.getContentAsString().contains("Kahve"));
    }

    @Test
    void resolveEndpointReturnsStructured404ForBadToken() throws Exception {
        mvc.perform(get("/api/public/locations/resolve").param("token", "nope"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.messages[0]").exists());
        mvc.perform(get("/api/public/locations/resolve").param("token", u2.qrToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("TEST-U02"));
    }

    @Test
    void customerSessionHasFixedTwentyFourHourLifetimeThatActivityDoesNotExtend() throws Exception {
        String raw = sessionFor(u1.qrToken());
        CustomerSession session = sessionRepository.findByTokenHashAndRevokedAtIsNull(OrderTokenSupport.hash(raw)).orElseThrow();
        assertEquals(java.time.Duration.ofHours(24), java.time.Duration.between(session.getCreatedAt(), session.getExpiresAt()));

        assertEquals(201, order(raw, cart(coffeeId, 1)).getResponse().getStatus());
        CustomerSession afterActivity = sessionRepository.findById(session.getId()).orElseThrow();
        assertEquals(session.getExpiresAt(), afterActivity.getExpiresAt(), "customer activity must not slide the fixed expiry");
    }

    @Test
    void expiredCustomerSessionCannotCreateAnOrder() throws Exception {
        String raw = sessionFor(u1.qrToken());
        CustomerSession session = sessionRepository.findByTokenHashAndRevokedAtIsNull(OrderTokenSupport.hash(raw)).orElseThrow();
        session.setExpiresAt(java.time.Instant.now().minusSeconds(1));
        sessionRepository.saveAndFlush(session);

        assertEquals(401, order(raw, cart(coffeeId, 1)).getResponse().getStatus());
        assertEquals(0, orderRepository.count());
    }
}
