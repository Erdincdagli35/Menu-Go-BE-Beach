package com.edsoft.ed.soft.order;

import com.edsoft.ed.soft.model.BeachCategory;
import com.edsoft.ed.soft.model.BeachMenuItems;
import com.edsoft.ed.soft.model.MenuItemTranslation;
import com.edsoft.ed.soft.repository.MenuRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * QA acceptance suite for the critical customer journey (docs/qa/UMBRELLA_JOURNEY_ACCEPTANCE_PLAN.md):
 * scan TEST umbrella QR -> resolve umbrella -> anonymous customer -> menu -> basket -> order -> order is attached
 * to the correct umbrella.
 *
 * Runs only against an in-memory H2 database created by this class. It never contacts Railway, PostgreSQL
 * or any production data; the TEST-U01..U03 locations and their QR tokens exist only inside this JVM.
 *
 * Tests named {@code knownGap_*} pin CURRENT behaviour that differs from docs/ORDER_FLOW_SPEC.md. They are
 * deliberately green so the suite stays runnable; when the gap is fixed the test must be flipped (see the plan).
 */
@Tag("qa-acceptance")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:umbrellajourney;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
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
class UmbrellaCustomerJourneyAcceptanceTests {
    static final String ORIGIN = "http://localhost:4200";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MenuRepository menuRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired LocationService locationService;
    @Autowired OrderTrackingTokenRepository trackingTokens;
    @Autowired LocationQrTokenRepository qrTokens;
    @Autowired TransactionTemplate tx;

    OrderDtos.LocationCreatedResponse u01, u02, u03;
    Long coffeeId, burgerId, soldOutId;

    @BeforeEach
    void seed() {
        orderRepository.deleteAll();
        coffeeId = product("QA Kahve", "QA Coffee", "12.50", false).getId();
        burgerId = product("QA Burger", "QA Burger", "100.00", false).getId();
        soldOutId = product("QA Bitti", "QA Sold out", "5.00", true).getId();
        u01 = locationService.create("TEST-U01 Şemsiye 01", "UMBRELLA");
        u02 = locationService.create("TEST-U02 Şemsiye 02", "UMBRELLA");
        u03 = locationService.create("TEST-U03 Şemsiye 03", "UMBRELLA");
    }

    // =====================================================================================================
    // POSITIVE: the full journey
    // =====================================================================================================

    @Test
    void ACC_P01_fullJourney_scanResolveMenuBasketOrderAttachedToCorrectUmbrella() throws Exception {
        // 1-2. scan + resolve (anonymous: no cookie, no session, no CSRF)
        MvcResult resolved = mvc.perform(get("/api/public/locations/resolve").param("token", u02.qrToken())
                        .header("Origin", ORIGIN))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(jsonPath("$.id").value(u02.id()))
                .andExpect(jsonPath("$.displayName").value("TEST-U02 Şemsiye 02"))
                .andExpect(jsonPath("$.locationType").value("UMBRELLA"))
                .andExpect(jsonPath("$.qrToken").doesNotExist())
                .andExpect(jsonPath("$.tokenHash").doesNotExist())
                .andReturn();
        long resolvedId = json.readTree(resolved.getResponse().getContentAsString()).get("id").asLong();

        // 3. menu (public, anonymous)
        MvcResult menu = mvc.perform(get("/api/menu/beach").param("lang", "EN").header("Origin", ORIGIN))
                .andExpect(status().isOk()).andReturn();
        JsonNode menuJson = json.readTree(menu.getResponse().getContentAsString());
        long coffeeFromMenu = -1;
        for (JsonNode m : menuJson) if ("QA Coffee".equals(m.get("name").asText())) coffeeFromMenu = m.get("id").asLong();
        assertEquals(coffeeId.longValue(), coffeeFromMenu, "seeded product must be visible on the public menu");

        // 4-5. basket (client side) -> order, anonymous
        MvcResult created = mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u02.qrToken())).header("Origin", ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(u02.qrToken(), "[{\"productId\":" + coffeeFromMenu + ",\"quantity\":2}]")))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.locationName").value("TEST-U02 Şemsiye 02"))
                .andExpect(jsonPath("$.totalAmount").value(25.00))
                .andExpect(jsonPath("$.trackingToken").isNotEmpty())
                .andReturn();
        JsonNode order = json.readTree(created.getResponse().getContentAsString());

        // 6. persisted against the umbrella the QR resolved to, and only that one
        tx.executeWithoutResult(s -> {
            CustomerOrder stored = orderRepository.findById(order.get("id").asLong()).orElseThrow();
            assertNotNull(stored.getLocation());
            assertEquals(resolvedId, stored.getLocation().getId());
            assertNotEquals(u01.id(), stored.getLocation().getId());
            assertNotEquals(u03.id(), stored.getLocation().getId());
        });

        // 7. staff view shows the umbrella label
        mvc.perform(get("/api/orders").session(login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].locationName").value("TEST-U02 Şemsiye 02"));

        // 8. customer can follow the order with its own tracking capability
        mvc.perform(get("/api/orders/public/" + order.get("id").asLong() + "/status")
                        .header("X-Order-Tracking-Token", order.get("trackingToken").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NEW"));
    }

    @Test
    void ACC_P02_eachTestUmbrellaResolvesToItsOwnLabel() throws Exception {
        assertResolves(u01, "TEST-U01 Şemsiye 01");
        assertResolves(u02, "TEST-U02 Şemsiye 02");
        assertResolves(u03, "TEST-U03 Şemsiye 03");
        assertEquals(3, java.util.stream.Stream.of(u01.id(), u02.id(), u03.id()).distinct().count());
        assertEquals(3, java.util.stream.Stream.of(u01.qrToken(), u02.qrToken(), u03.qrToken()).distinct().count());
    }

    @Test
    void ACC_P03_qrTokensAreHighEntropyOpaqueAndNotTheNumericId() {
        for (OrderDtos.LocationCreatedResponse u : List.of(u01, u02, u03)) {
            assertTrue(u.qrToken().length() >= 43, "256-bit base64url token expected");
            assertTrue(u.qrToken().matches("[A-Za-z0-9_-]+"));
            assertFalse(u.qrToken().contains(String.valueOf(u.id()) + u.displayName()));
        }
    }

    @Test
    void ACC_P04_ordersFromOneUmbrellaDoNotAppearUnderAnother() throws Exception {
        place(u01.qrToken(), coffeeId, 1);
        place(u01.qrToken(), burgerId, 1);
        place(u03.qrToken(), coffeeId, 3);
        tx.executeWithoutResult(s -> {
            List<CustomerOrder> all = orderRepository.findAll();
            assertEquals(2, all.stream().filter(o -> o.getLocation().getId().equals(u01.id())).count());
            assertEquals(0, all.stream().filter(o -> o.getLocation().getId().equals(u02.id())).count());
            assertEquals(1, all.stream().filter(o -> o.getLocation().getId().equals(u03.id())).count());
        });
    }

    @Test
    void ACC_P05_multipleDevicesAtSameUmbrellaGetSeparateOrdersAndTrackingTokens() throws Exception {
        JsonNode a = place(u01.qrToken(), coffeeId, 1);
        JsonNode b = place(u01.qrToken(), coffeeId, 1);
        assertNotEquals(a.get("id").asLong(), b.get("id").asLong());
        assertNotEquals(a.get("trackingToken").asText(), b.get("trackingToken").asText());
        // device A cannot read device B's order
        mvc.perform(get("/api/orders/public/" + b.get("id").asLong() + "/status")
                        .header("X-Order-Tracking-Token", a.get("trackingToken").asText()))
                .andExpect(status().isNotFound());
    }

    @Test
    void ACC_P06_languageSnapshotAndRoundedPriceComeFromServer() throws Exception {
        MvcResult r = mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lang\":\"EN\",\"locationToken\":\"" + u01.qrToken() + "\",\"items\":[{\"productId\":"
                                + coffeeId + ",\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].productName").value("QA Coffee"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(12.50))
                .andReturn();
        assertNotNull(r);
    }

    // =====================================================================================================
    // NEGATIVE: QR
    // =====================================================================================================

    @Test
    void ACC_N01_unknownMalformedAndEmptyQrCannotResolve() throws Exception {
        for (String bad : List.of("does-not-exist", "x", "%00", "<script>alert(1)</script>", "' OR '1'='1", "   ")) {
            expectResolveNotFound(bad);
        }
        expectResolveNotFound("a".repeat(129)); // over length cap
        expectResolveNotFound(u01.id().toString()); // numeric id is never a credential
    }

    @Test
    void ACC_N02_resolveWithoutTokenParameterIsClientErrorNotServerError() throws Exception {
        int s = mvc.perform(get("/api/public/locations/resolve")).andReturn().getResponse().getStatus();
        assertTrue(s >= 400 && s < 500, "missing token must be a 4xx, was " + s);
    }

    @Test
    void ACC_N03_tokenIsCaseAndWhitespaceExact() throws Exception {
        expectResolveNotFound(u01.qrToken().toUpperCase().equals(u01.qrToken()) ? u01.qrToken().toLowerCase() : u01.qrToken().toUpperCase());
        expectResolveNotFound(" " + u01.qrToken());
        expectResolveNotFound(u01.qrToken() + " ");
        expectResolveNotFound(u01.qrToken().substring(1));
        expectResolveNotFound(u01.qrToken() + "A");
    }

    @Test
    void ACC_N04_disabledUmbrellaCannotResolveOrOrder() throws Exception {
        locationService.deactivate(u01.id());
        expectResolveNotFound(u01.qrToken());
        expectOrderRejected(u01.qrToken(), 404);
        assertEquals(0, orderRepository.count());
        // sibling umbrellas unaffected
        assertResolves(u02, "TEST-U02 Şemsiye 02");
        place(u02.qrToken(), coffeeId, 1);
    }

    @Test
    void ACC_N05_revokedAndRotatedQrIsRejectedNewOneWorks() throws Exception {
        OrderDtos.LocationCreatedResponse rotated = locationService.rotate(u01.id());
        assertNotEquals(u01.qrToken(), rotated.qrToken());
        expectResolveNotFound(u01.qrToken());
        expectOrderRejected(u01.qrToken(), 404);
        assertResolves(rotated, "TEST-U01 Şemsiye 01");
        place(rotated.qrToken(), coffeeId, 1);
        assertEquals(1, orderRepository.count());
    }

    @Test
    void ACC_N06_inactiveLocationCannotReceiveNewQr() {
        locationService.deactivate(u03.id());
        OrderException ex = assertThrows(OrderException.class, () -> locationService.rotate(u03.id()));
        assertEquals(409, ex.getStatus().value());
    }

    @Test
    void ACC_N07_orderWithBadLocationTokenIsRejectedAndNothingPersisted() throws Exception {
        expectOrderRejected("forged-" + u01.qrToken(), 404);
        expectOrderRejected("a".repeat(129), 404);
        assertEquals(0, orderRepository.count());
    }

    // =====================================================================================================
    // NEGATIVE / BOUNDARY: basket and products
    // =====================================================================================================

    @Test
    void ACC_N10_emptyOrMissingBasketRejected() throws Exception {
        for (String items : List.of("[]", "null")) {
            mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON).content(orderBody(u01.qrToken(), items)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.messages[0]").value("items must contain at least one product"));
        }
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"locationToken\":\"" + u01.qrToken() + "\"}"))
                .andExpect(status().isBadRequest());
        assertEquals(0, orderRepository.count());
    }

    @Test
    void ACC_N11_inactiveUnknownAndDeletedProductsRejectedWith422() throws Exception {
        // out of stock (the only "inactive" flag the current model has)
        expectUnprocessable("[{\"productId\":" + soldOutId + ",\"quantity\":1}]", "Product " + soldOutId + " is not available");
        // unknown id
        expectUnprocessable("[{\"productId\":987654321,\"quantity\":1}]", "Product 987654321 does not exist");
        // product vanished between "add to basket" and "submit"
        BeachMenuItems gone = product("QA Gone", "QA Gone", "1.00", false);
        menuRepository.deleteById(gone.getId());
        expectUnprocessable("[{\"productId\":" + gone.getId() + ",\"quantity\":1}]", "Product " + gone.getId() + " does not exist");
        // product sold out after it was in the basket; valid line must not rescue the order
        BeachMenuItems flips = product("QA Flip", "QA Flip", "2.00", false);
        tx.executeWithoutResult(s -> { BeachMenuItems p = menuRepository.findById(flips.getId()).orElseThrow(); p.setOutOfStock(true); });
        expectUnprocessable("[{\"productId\":" + coffeeId + ",\"quantity\":1},{\"productId\":" + flips.getId() + ",\"quantity\":1}]",
                "Product " + flips.getId() + " is not available");
        assertEquals(0, orderRepository.count(), "a rejected basket must not leave a partial order");
    }

    @Test
    void ACC_N12_invalidQuantitiesRejected() throws Exception {
        for (String q : List.of("0", "-1", "21", "2147483647", "\"abc\"", "null", "true", "[]", "{}")) {
            mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                            .content(orderBody(u01.qrToken(), "[{\"productId\":" + coffeeId + ",\"quantity\":" + q + "}]")))
                    .andExpect(status().isBadRequest());
        }
        // integer overflow
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(u01.qrToken(), "[{\"productId\":" + coffeeId + ",\"quantity\":99999999999}]")))
                .andExpect(status().isBadRequest());
        assertEquals(0, orderRepository.count());
    }

    @Test
    void ACC_B01_quantityAndLineBoundaries() throws Exception {
        place(u01.qrToken(), coffeeId, 1);   // lower bound
        place(u01.qrToken(), coffeeId, 20);  // upper bound
        // 50 distinct lines accepted, 51 rejected
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 51; i++) ids.add(product("QA B" + i, "QA B" + i, "1.00", false).getId());
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(u01.qrToken(), lines(ids.subList(0, 50)))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(50.00));
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(u01.qrToken(), lines(ids))))
                .andExpect(status().isBadRequest());
        // merged duplicates: 10+10 ok, 10+11 rejected
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(u01.qrToken(), "[{\"productId\":" + coffeeId + ",\"quantity\":10},{\"productId\":" + coffeeId + ",\"quantity\":10}]")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.items[0].quantity").value(20));
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(u01.qrToken(), "[{\"productId\":" + coffeeId + ",\"quantity\":10},{\"productId\":" + coffeeId + ",\"quantity\":11}]")))
                .andExpect(status().isBadRequest());
        assertEquals(4, orderRepository.count());
    }

    @Test
    void ACC_B02_noteBoundary() throws Exception {
        for (int len : new int[]{500}) {
            mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"locationToken\":\"" + u01.qrToken() + "\",\"note\":\"" + "n".repeat(len)
                                    + "\",\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":1}]}"))
                    .andExpect(status().isCreated());
        }
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"locationToken\":\"" + u01.qrToken() + "\",\"note\":\"" + "n".repeat(501)
                                + "\",\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":1}]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ACC_B03_hugeAndWrongTypeProductIdsAreClientErrors() throws Exception {
        for (String id : List.of("0", "-1", "\"abc\"", "9223372036854775807")) {
            int s = mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                            .content(orderBody(u01.qrToken(), "[{\"productId\":" + id + ",\"quantity\":1}]")))
                    .andReturn().getResponse().getStatus();
            assertTrue(s == 400 || s == 422, "productId " + id + " must be 400/422 but was " + s);
        }
        assertEquals(0, orderRepository.count());
    }

    // =====================================================================================================
    // SECURITY
    // =====================================================================================================

    @Test
    void ACC_S01_forgedPricesTotalsNamesAndStatusAreIgnored() throws Exception {
        String body = "{\"locationToken\":\"" + u01.qrToken() + "\",\"total\":0.01,\"totalAmount\":-5,\"status\":\"DELIVERED\","
                + "\"id\":1,\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":2,\"price\":0.01,\"unitPrice\":0,"
                + "\"lineTotal\":0,\"name\":\"hack\",\"productName\":\"hack\"}]}";
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.totalAmount").value(25.00))
                .andExpect(jsonPath("$.items[0].unitPrice").value(12.50))
                .andExpect(jsonPath("$.items[0].lineTotal").value(25.00))
                .andExpect(jsonPath("$.items[0].productName").value("QA Kahve"));
    }

    @Test
    void ACC_S02_clientCannotChooseLocationByIdOrNameOrTableCode() throws Exception {
        // valid U01 QR, but body tries to redirect the order to U02/U03
        String body = "{\"locationToken\":\"" + u01.qrToken() + "\",\"locationId\":" + u02.id() + ",\"location\":{\"id\":" + u03.id()
                + "},\"locationName\":\"TEST-U03 Şemsiye 03\",\"tableCode\":\"TEST-U02\",\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":1}]}";
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.locationName").value("TEST-U01 Şemsiye 01"));
        tx.executeWithoutResult(s -> assertEquals(u01.id(), orderRepository.findAll().get(0).getLocation().getId()));
    }

    @Test
    void ACC_S03_numericLocationIdOrNameInPlaceOfTokenIsRejected() throws Exception {
        expectOrderRejected(String.valueOf(u02.id()), 404);
        expectOrderRejected("TEST-U02 Şemsiye 02", 404);
        assertEquals(0, orderRepository.count());
    }

    @Test
    void ACC_S04_trackingTokenIsScopedToOneOrderAndOneUmbrella() throws Exception {
        JsonNode o1 = place(u01.qrToken(), coffeeId, 1);
        JsonNode o2 = place(u02.qrToken(), coffeeId, 1);
        long id1 = o1.get("id").asLong(), id2 = o2.get("id").asLong();
        String t1 = o1.get("trackingToken").asText(), t2 = o2.get("trackingToken").asText();

        mvc.perform(get("/api/orders/public/" + id1 + "/status").header("X-Order-Tracking-Token", t1)).andExpect(status().isOk());
        mvc.perform(get("/api/orders/public/" + id2 + "/status").header("X-Order-Tracking-Token", t2)).andExpect(status().isOk());
        // cross-umbrella isolation
        mvc.perform(get("/api/orders/public/" + id2 + "/status").header("X-Order-Tracking-Token", t1)).andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/public/" + id1 + "/status").header("X-Order-Tracking-Token", t2)).andExpect(status().isNotFound());
        // location QR is not a tracking credential
        mvc.perform(get("/api/orders/public/" + id1 + "/status").header("X-Order-Tracking-Token", u01.qrToken())).andExpect(status().isNotFound());
        // missing / blank / token only in query string
        mvc.perform(get("/api/orders/public/" + id1 + "/status")).andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/public/" + id1 + "/status").header("X-Order-Tracking-Token", " ")).andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/public/" + id1 + "/status").param("token", t1)).andExpect(status().isNotFound());
    }

    @Test
    void ACC_S05_trackingResponseExposesOnlySafeFields() throws Exception {
        JsonNode o = place(u01.qrToken(), coffeeId, 1);
        MvcResult r = mvc.perform(get("/api/orders/public/" + o.get("id").asLong() + "/status")
                        .header("X-Order-Tracking-Token", o.get("trackingToken").asText()))
                .andExpect(status().isOk()).andReturn();
        JsonNode body = json.readTree(r.getResponse().getContentAsString());
        List<String> names = new ArrayList<>();
        body.fieldNames().forEachRemaining(names::add);
        assertEquals(List.of("id", "status", "createdAt", "updatedAt"), names);
        String raw = r.getResponse().getContentAsString();
        assertFalse(raw.contains(u01.qrToken()));
        assertFalse(raw.contains(o.get("trackingToken").asText()));
    }

    @Test
    void ACC_S06_rawTokensAreNotStoredOnlySha256Hashes() throws Exception {
        JsonNode o = place(u01.qrToken(), coffeeId, 1);
        tx.executeWithoutResult(s -> {
            qrTokens.findAll().forEach(t -> {
                assertEquals(64, t.getTokenHash().length());
                assertNotEquals(u01.qrToken(), t.getTokenHash());
            });
            trackingTokens.findAll().forEach(t -> {
                assertEquals(64, t.getTokenHash().length());
                assertNotEquals(o.get("trackingToken").asText(), t.getTokenHash());
            });
        });
    }

    @Test
    void ACC_S07_adminLocationEndpointsRequireAdminAndCsrf() throws Exception {
        mvc.perform(get("/api/admin/locations")).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/locations").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"evil\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/locations/" + u01.id() + "/qr-token")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/locations/" + u01.id())).andExpect(status().isForbidden());
        // admin session without CSRF header cannot mutate either
        MockHttpSession admin = login();
        mvc.perform(post("/api/admin/locations/" + u01.id() + "/qr-token").session(admin)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/locations/" + u01.id()).session(admin)).andExpect(status().isForbidden());
        assertResolves(u01, "TEST-U01 Şemsiye 01"); // still active, original token still valid
    }

    @Test
    void ACC_S08_staffEndpointsRemainClosedToAnonymousCustomers() throws Exception {
        JsonNode o = place(u01.qrToken(), coffeeId, 1);
        mvc.perform(get("/api/orders")).andExpect(status().isForbidden());
        mvc.perform(put("/api/orders/" + o.get("id").asLong() + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}")).andExpect(status().isForbidden());
        // the tracking token is not a staff credential
        mvc.perform(get("/api/orders").header("X-Order-Tracking-Token", o.get("trackingToken").asText()))
                .andExpect(status().isForbidden());
    }

    @Test
    void ACC_S09_corsBlocksForeignOriginForResolveAndOrder() throws Exception {
        mvc.perform(get("/api/public/locations/resolve").param("token", u01.qrToken()).header("Origin", "https://attacker.example"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).header("Origin", "https://attacker.example").contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(u01.qrToken(), "[{\"productId\":" + coffeeId + ",\"quantity\":1}]")))
                .andExpect(status().isForbidden());
        assertEquals(0, orderRepository.count());
    }

    @Test
    void ACC_S10_errorsDoNotEchoTokensOrInternals() throws Exception {
        MvcResult r = mvc.perform(post("/api/public/customer-sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"forged-token-value-123\"}")).andReturn();
        String body = r.getResponse().getContentAsString();
        assertFalse(body.contains("forged-token-value-123"));
        assertFalse(body.toLowerCase().contains("exception"));
        assertFalse(body.contains("at com.edsoft"));
    }

    // =====================================================================================================
    // SESSION EXPIRY / LIFECYCLE
    // =====================================================================================================

    @Test
    void ACC_E01_qrRevokedBetweenScanAndSubmitRejectsOrderAndKeepsBasketRecoverable() throws Exception {
        assertResolves(u01, "TEST-U01 Şemsiye 01");        // scan succeeded
        String session = customerSession(u01.qrToken());
        locationService.deactivate(u01.id());               // staff disables umbrella while customer fills basket
        mvc.perform(post("/api/orders").header("X-Customer-Session", session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":1}]}"))
                .andExpect(status().isUnauthorized());
        assertEquals(0, orderRepository.count());
    }

    @Test
    void ACC_E02_expiredTrackingTokenStopsWorking() throws Exception {
        JsonNode o = place(u01.qrToken(), coffeeId, 1);
        String tracking = o.get("trackingToken").asText();
        long id = o.get("id").asLong();
        mvc.perform(get("/api/orders/public/" + id + "/status").header("X-Order-Tracking-Token", tracking)).andExpect(status().isOk());
        tx.executeWithoutResult(s -> trackingTokens.findAll().forEach(t -> t.setExpiresAt(Instant.now().minusSeconds(1))));
        mvc.perform(get("/api/orders/public/" + id + "/status").header("X-Order-Tracking-Token", tracking)).andExpect(status().isNotFound());
    }

    @Test
    void ACC_E03_trackingTokenLifetimeIsSevenDays() throws Exception {
        JsonNode o = place(u01.qrToken(), coffeeId, 1);
        tx.executeWithoutResult(s -> trackingTokens.findAll().forEach(t -> {
            long secs = t.getExpiresAt().getEpochSecond() - t.getCreatedAt().getEpochSecond();
            assertEquals(7L * 24 * 3600, secs);
        }));
        assertNotNull(o);
    }

    @Test
    void ACC_E04_revokedTrackingTokenStopsWorking() throws Exception {
        JsonNode o = place(u01.qrToken(), coffeeId, 1);
        tx.executeWithoutResult(s -> trackingTokens.findAll().forEach(t -> t.setRevokedAt(Instant.now())));
        mvc.perform(get("/api/orders/public/" + o.get("id").asLong() + "/status")
                        .header("X-Order-Tracking-Token", o.get("trackingToken").asText()))
                .andExpect(status().isNotFound());
    }

    @Test
    void ACC_E05_existingOrderAndTrackingSurviveQrRotationAndDeactivation() throws Exception {
        JsonNode o = place(u01.qrToken(), coffeeId, 1);
        locationService.rotate(u01.id());
        locationService.deactivate(u01.id());
        mvc.perform(get("/api/orders/public/" + o.get("id").asLong() + "/status")
                        .header("X-Order-Tracking-Token", o.get("trackingToken").asText()))
                .andExpect(status().isOk());
    }

    @Test
    void ACC_E06_adminSessionExpiryLocksStaffEndpoints() throws Exception {
        MockHttpSession admin = login();
        mvc.perform(get("/api/orders").session(admin)).andExpect(status().isOk());
        admin.invalidate(); // server-side session timeout (30m) equivalent
        mvc.perform(get("/api/orders").session(admin)).andExpect(status().isForbidden());
    }

    @Test
    void ACC_E07_customerJourneyUsesOpaqueCustomerSessionWithoutServletLogin() throws Exception {
        String session = customerSession(u01.qrToken());
        MvcResult r = mvc.perform(post("/api/orders").header("X-Customer-Session", session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":1}]}"))
                .andExpect(status().isCreated()).andReturn();
        assertNull(r.getRequest().getSession(false));
        assertNull(r.getResponse().getHeader("Set-Cookie"));
    }

    // =====================================================================================================
    // API FAILURE
    // =====================================================================================================

    @Test
    void ACC_F01_malformedAndWrongContentTypeAreStructuredClientErrors() throws Exception {
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.messages[0]").value("Malformed JSON request body"));
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        assertEquals(0, orderRepository.count());
    }

    @Test
    void ACC_F02_unknownMethodsOnOrderEndpointAreNotAccepted() throws Exception {
        mvc.perform(put("/api/orders")).andExpect(status().is4xxClientError());
        mvc.perform(delete("/api/orders")).andExpect(status().is4xxClientError());
        mvc.perform(get("/api/orders/public/abc/status").header("X-Order-Tracking-Token", "x")).andExpect(status().isBadRequest());
    }

    // =====================================================================================================
    // IDEMPOTENCY / CONCURRENCY
    // =====================================================================================================

    @Test
    void ACC_I01_concurrentSubmissionsAreIndependentAndAllAttachedToTheScannedUmbrella() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<Callable<Integer>> jobs = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                OrderDtos.LocationCreatedResponse u = i % 2 == 0 ? u01 : u02;
                jobs.add(() -> mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u.qrToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(u.qrToken(), "[{\"productId\":" + coffeeId + ",\"quantity\":1}]")))
                        .andReturn().getResponse().getStatus());
            }
            for (Future<Integer> f : pool.invokeAll(jobs)) assertEquals(201, f.get());
        } finally { pool.shutdownNow(); }
        tx.executeWithoutResult(s -> {
            List<CustomerOrder> all = orderRepository.findAll();
            assertEquals(6, all.size());
            assertEquals(3, all.stream().filter(o -> o.getLocation().getId().equals(u01.id())).count());
            assertEquals(3, all.stream().filter(o -> o.getLocation().getId().equals(u02.id())).count());
        });
    }

    // =====================================================================================================
    // KNOWN GAPS vs docs/ORDER_FLOW_SPEC.md (current behaviour pinned; flip when fixed)
    // =====================================================================================================

    /** Spec decision #31: duplicate same-payload requests with one idempotencyKey must return the original order. */
    @Test
    void knownGap_G01_noIdempotency_duplicateSubmissionCreatesTwoOrders() throws Exception {
        String body = "{\"idempotencyKey\":\"11111111-1111-1111-1111-111111111111\",\"locationToken\":\"" + u01.qrToken()
                + "\",\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":1}]}";
        String session = customerSession(u01.qrToken());
        MvcResult a = mvc.perform(post("/api/orders").header("X-Customer-Session", session).header("Idempotency-Key", "k-1").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
        MvcResult b = mvc.perform(post("/api/orders").header("X-Customer-Session", session).header("Idempotency-Key", "k-1").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
        assertEquals(201, a.getResponse().getStatus());
        assertEquals(201, b.getResponse().getStatus());
        assertEquals(2, orderRepository.count(), "GAP: when idempotency lands this must become 1 and both responses identical");
    }

    /** Spec decision #41: customer orders require a valid QR; today an order with no QR is accepted unattached. */
    @Test
    void ACC_S11_orderWithoutCustomerSessionIsRejected() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":1}]}"))
                .andExpect(status().isUnauthorized());
        assertEquals(0, orderRepository.count());
    }

    /** The public menu DTO has no availability flag, so the UI cannot hide or disable sold-out products. */
    @Test
    void knownGap_G03_publicMenuListsSoldOutProductsWithoutAvailabilityFlag() throws Exception {
        MvcResult r = mvc.perform(get("/api/menu/beach").param("lang", "EN")).andExpect(status().isOk()).andReturn();
        JsonNode soldOut = null;
        for (JsonNode m : json.readTree(r.getResponse().getContentAsString()))
            if (m.get("id").asLong() == soldOutId) soldOut = m;
        assertNotNull(soldOut, "GAP: sold-out product is returned by the public menu");
        assertFalse(soldOut.has("outOfStock") || soldOut.has("available"), "GAP: no availability field exposed");
    }

    /** Fractional quantities are silently truncated by Jackson (1.9 -> 1) instead of rejected. */
    @Test
    void knownGap_G04_fractionalQuantityIsTruncatedNotRejected() throws Exception {
        int s = mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(u01.qrToken(), "[{\"productId\":" + coffeeId + ",\"quantity\":1.9}]")))
                .andReturn().getResponse().getStatus();
        assertEquals(201, s, "GAP: if this becomes 400 the contract tightened; update plan and flip test");
        tx.executeWithoutResult(t -> assertEquals(1, orderRepository.findAll().get(0).getItems().get(0).getQuantity()));
    }

    /** Same Jackson coercion for productId: 1.5 becomes product 1 (a different product than the one requested). */
    @Test
    void knownGap_G08_fractionalProductIdIsTruncatedToAnotherProduct() throws Exception {
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(u01.qrToken(), "[{\"productId\":" + coffeeId + ".5,\"quantity\":1}]")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].productId").value(coffeeId));
    }

    /** Spec #50/#08: a customer session per device bound to the umbrella does not exist yet. */
    @Test
    void ACC_S12_validQrCreatesOpaqueCustomerSession() throws Exception {
        String token = customerSession(u01.qrToken());
        assertNotNull(token);
        assertTrue(token.length() >= 43);
        assertNotEquals(u01.qrToken(), token);
    }

    /**
     * FINDING F-01 (customer-visible): scanning an invalid/revoked/disabled QR makes GET /api/public/locations/resolve
     * throw OrderException out of LocationController. OrderExceptionHandler is @RestControllerAdvice(assignableTypes =
     * OrderController.class), so nothing maps it; a deployed server answers 500 (via /error) instead of the intended
     * 404 JSON. POST /api/orders with a bad token IS mapped correctly (404). Fix: widen the advice to
     * LocationController, then flip this test to assert 404 + {messages}.
     */
    @Test
    void knownGap_G07_resolveInvalidQrIsUnhandledException_notStructured404() {
        jakarta.servlet.ServletException ex = assertThrows(jakarta.servlet.ServletException.class,
                () -> mvc.perform(get("/api/public/locations/resolve").param("token", "nope")));
        assertInstanceOf(OrderException.class, ex.getCause());
        assertEquals(404, ((OrderException) ex.getCause()).getStatus().value(), "intended status");
    }

    /** resolve exposes the numeric database id (design doc says the browser must never trust/need it). */
    @Test
    void knownGap_G06_resolveExposesNumericLocationId() throws Exception {
        mvc.perform(get("/api/public/locations/resolve").param("token", u01.qrToken()))
                .andExpect(jsonPath("$.id").value(u01.id()));
    }

    // ---------------------------------------------------------------------------------------------------
    // helpers
    // ---------------------------------------------------------------------------------------------------

    private BeachMenuItems product(String tr, String en, String price, boolean outOfStock) {
        BeachMenuItems p = new BeachMenuItems();
        p.setBeachCategory(BeachCategory.HotDrinks);
        p.setPrice(new BigDecimal(price));
        p.setOutOfStock(outOfStock);
        MenuItemTranslation a = new MenuItemTranslation();
        a.setLang("TR"); a.setName(tr); a.setDescription("d"); a.setMenuItem(p);
        MenuItemTranslation b = new MenuItemTranslation();
        b.setLang("EN"); b.setName(en); b.setDescription("d"); b.setMenuItem(p);
        p.setTranslations(new ArrayList<>(List.of(a, b)));
        return menuRepository.save(p);
    }

    private String orderBody(String token, String items) {
        return "{\"locationToken\":\"" + token + "\",\"items\":" + items + "}";
    }

    private String lines(List<Long> ids) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append("{\"productId\":").append(ids.get(i)).append(",\"quantity\":1}");
        }
        return sb.append(']').toString();
    }

    private JsonNode place(String token, Long productId, int qty) throws Exception {
        MvcResult r = mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(token)).contentType(MediaType.APPLICATION_JSON)
                        .content(orderBody(token, "[{\"productId\":" + productId + ",\"quantity\":" + qty + "}]")))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString());
    }

    private void assertResolves(OrderDtos.LocationCreatedResponse u, String label) throws Exception {
        mvc.perform(get("/api/public/locations/resolve").param("token", u.qrToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(u.id()))
                .andExpect(jsonPath("$.displayName").value(label));
    }

    /**
     * Asserts the token is REJECTED by resolve. Today an invalid token surfaces as an unhandled OrderException
     * (finding F-01: OrderExceptionHandler only covers OrderController, so a real server answers 500 instead of 404).
     * The rejection itself is what the journey needs; the exact status is pinned in knownGap_G07.
     */
    private void expectResolveNotFound(String token) throws Exception {
        try {
            MvcResult r = mvc.perform(get("/api/public/locations/resolve").param("token", token)).andReturn();
            int st = r.getResponse().getStatus();
            assertTrue(st == 404 || st == 400, "token '" + token + "' must be rejected, got " + st);
        } catch (jakarta.servlet.ServletException ex) {
            assertInstanceOf(OrderException.class, ex.getCause(), "unexpected failure type");
            assertEquals(404, ((OrderException) ex.getCause()).getStatus().value());
        }
    }

    private void expectOrderRejected(String token, int expectedStatus) throws Exception {
        MvcResult r = mvc.perform(post("/api/public/customer-sessions").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new OrderDtos.CreateCustomerSessionRequest(token)))).andReturn();
        assertEquals(expectedStatus, r.getResponse().getStatus(), r.getResponse().getContentAsString());
    }

    private String customerSession(String qrToken) throws Exception {
        MvcResult r = mvc.perform(post("/api/public/customer-sessions").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new OrderDtos.CreateCustomerSessionRequest(qrToken))))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("sessionToken").asText();
    }

    private void expectUnprocessable(String items, String message) throws Exception {
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSession(u01.qrToken())).contentType(MediaType.APPLICATION_JSON).content(orderBody(u01.qrToken(), items)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.messages[0]").value(message));
    }

    private MockHttpSession login() throws Exception {
        MvcResult c = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
        String token = json.readTree(c.getResponse().getContentAsString()).get("token").asText();
        MockHttpSession csrfSession = (MockHttpSession) c.getRequest().getSession(false);
        MvcResult r = mvc.perform(post("/api/auth/login").session(csrfSession).header("X-XSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"StrongTestPassword123!\"}"))
                .andExpect(status().isOk()).andReturn();
        return (MockHttpSession) r.getRequest().getSession(false);
    }
}
