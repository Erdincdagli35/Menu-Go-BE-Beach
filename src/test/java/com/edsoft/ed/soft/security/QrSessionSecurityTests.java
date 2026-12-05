package com.edsoft.ed.soft.security;

import com.edsoft.ed.soft.model.BeachCategory;
import com.edsoft.ed.soft.model.BeachMenuItems;
import com.edsoft.ed.soft.model.MenuItemTranslation;
import com.edsoft.ed.soft.order.LocationService;
import com.edsoft.ed.soft.order.OrderDtos;
import com.edsoft.ed.soft.order.OrderRepository;
import com.edsoft.ed.soft.order.OrderTrackingToken;
import com.edsoft.ed.soft.order.OrderTrackingTokenRepository;
import com.edsoft.ed.soft.repository.MenuRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Security regression tests for the umbrella QR flow (issues #8 / #9, Kuzey audit).
 *
 * Isolated on purpose: own H2 database, own file, no changes to shared auth/QR/order code. Only synthetic tokens
 * created by the test itself are used; no real umbrella QR, secret, Railway variable or Railway database is touched.
 * See docs/security/qr-session-audit.md for findings (SEC-xx ids referenced below).
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:secaudit;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=update",
        "app.security.admin.username=admin",
        "app.security.admin.password=AuditOnlyTestPassword-123!",
        "app.cors.allowed-origins=http://localhost:4200",
        "server.servlet.session.cookie.secure=false"
})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class QrSessionSecurityTests {
    static final String ADMIN_PASSWORD = "AuditOnlyTestPassword-123!";
    static final String WRONG_PASSWORD = "wrong-password-canary-9f3a";
    static final String ALLOWED_ORIGIN = "http://localhost:4200";
    static final String EVIL_ORIGIN = "https://evil.example";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MenuRepository menuRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired OrderTrackingTokenRepository trackingTokens;
    @Autowired LocationService locationService;

    Long productId;

    @BeforeEach
    void seed() {
        trackingTokens.deleteAll();
        orderRepository.deleteAll();
        BeachMenuItems p = new BeachMenuItems();
        p.setBeachCategory(BeachCategory.HotDrinks);
        p.setPrice(new BigDecimal("10.00"));
        p.setOutOfStock(false);
        MenuItemTranslation t = new MenuItemTranslation();
        t.setLang("TR"); t.setName("Kahve"); t.setDescription("d"); t.setMenuItem(p);
        p.setTranslations(new ArrayList<>(List.of(t)));
        productId = menuRepository.save(p).getId();
    }

    // ------------------------------------------------------------------ QR scan -> session

    @Test
    void validQrResolveReturnsOnlyLocationIdentityAndSetsNoCookie() throws Exception {
        OrderDtos.LocationCreatedResponse umbrella = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        MvcResult r = mvc.perform(get("/api/public/locations/resolve").param("token", umbrella.qrToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("TEST-Umbrella-A"))
                .andReturn();
        JsonNode body = json.readTree(r.getResponse().getContentAsString());
        assertEquals(List.of("displayName", "id", "locationType"), fieldNames(body),
                "resolve must expose only location identity, never orders, tokens or history");
        assertFalse(r.getResponse().getContentAsString().contains(umbrella.qrToken()), "token must not be echoed");
        assertNull(r.getResponse().getHeader("Set-Cookie"), "SEC-01: resolve currently establishes no session");
        assertNull(r.getRequest().getSession(false));
    }

    /**
     * Critical acceptance: a real active umbrella QR must establish a constrained anonymous session.
     * NOT implemented on test today (SEC-01): resolve is stateless, so there is no server-side binding between a
     * scan and later order/tracking calls. Enable once Mira's session design lands; expected contract below.
     */
    @Test
    @Disabled("SEC-01 pending Mira: QR scan does not yet establish a constrained anonymous session")
    void qrScanEstablishesConstrainedSessionBoundToOneUmbrella() throws Exception {
        OrderDtos.LocationCreatedResponse umbrella = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        MvcResult r = mvc.perform(get("/api/public/locations/resolve").param("token", umbrella.qrToken()))
                .andExpect(status().isOk()).andReturn();
        assertNotNull(r.getRequest().getSession(false), "scan must create an anonymous session");
        // The session must be usable for this umbrella's orders only and never for the admin list.
        mvc.perform(get("/api/orders").session((MockHttpSession) r.getRequest().getSession(false)))
                .andExpect(status().isForbidden());
    }

    @Test
    void qrTokenAloneNeverRevealsOrderHistory() throws Exception {
        OrderDtos.LocationCreatedResponse umbrella = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        placeOrder(umbrella.qrToken());
        String qr = umbrella.qrToken();
        // QR token offered through every channel a client could plausibly use
        mvc.perform(get("/api/orders").param("token", qr).param("locationToken", qr)).andExpect(status().isForbidden());
        mvc.perform(get("/api/orders").header("X-Order-Tracking-Token", qr)).andExpect(status().isForbidden());
        mvc.perform(get("/api/orders").header("Authorization", "Bearer " + qr)).andExpect(status().isForbidden());
        mvc.perform(get("/api/orders").cookie(new jakarta.servlet.http.Cookie("JSESSIONID", qr))).andExpect(status().isForbidden());
        mvc.perform(get("/api/orders").header("Cookie", "XSRF-TOKEN=" + qr)).andExpect(status().isForbidden());
        // there is no per-location order listing for anonymous callers
        mvc.perform(get("/api/public/locations/" + umbrella.id() + "/orders").param("token", qr)).andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/public").param("token", qr)).andExpect(status().isNotFound());
        // admin surface stays closed
        mvc.perform(get("/api/admin/locations").param("token", qr)).andExpect(status().isForbidden());
    }

    @Test
    void qrTokenIsNotAnOrderTrackingCredential() throws Exception {
        OrderDtos.LocationCreatedResponse umbrella = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        long orderId = placeOrder(umbrella.qrToken()).id;
        mvc.perform(get("/api/orders/public/" + orderId + "/status").header("X-Order-Tracking-Token", umbrella.qrToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void anonymousFlowNeverIssuesACookieOrSession() throws Exception {
        OrderDtos.LocationCreatedResponse umbrella = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        PlacedOrder o = placeOrder(umbrella.qrToken());
        assertNull(o.result.getResponse().getHeader("Set-Cookie"));
        assertNull(o.result.getRequest().getSession(false));
        MvcResult track = mvc.perform(get("/api/orders/public/" + o.id + "/status").header("X-Order-Tracking-Token", o.trackingToken))
                .andExpect(status().isOk()).andReturn();
        assertNull(track.getResponse().getHeader("Set-Cookie"));
    }

    // ------------------------------------------------------------------ invalid / rotated / revoked tokens

    @Test
    void invalidMalformedAndOversizedQrTokensAreRejectedWithoutServerError() throws Exception {
        String[] bad = {"", " ", "nope", "A".repeat(129), "A".repeat(5000), "' OR '1'='1", "../../etc/passwd",
                "<script>alert(1)</script>", "%00", "\u202e\u0000"};
        for (String token : bad) {
            Resolved r = resolve(token);
            assertEquals(404, r.status(), "token '" + abbreviate(token) + "' gave " + r.status());
            assertFalse(r.message().contains("at com.edsoft") || r.message().contains("org.hibernate"),
                    "no stack trace / internals in error message");
        }
        mvc.perform(get("/api/public/locations/resolve")).andExpect(status().is4xxClientError());
    }

    @Test
    void rotatedQrTokenIsRevokedForResolveAndForOrdering() throws Exception {
        OrderDtos.LocationCreatedResponse first = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        OrderDtos.LocationCreatedResponse second = locationService.rotate(first.id());
        assertNotEquals(first.qrToken(), second.qrToken());
        assertEquals(404, resolve(first.qrToken()).status());
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(orderBody(first.qrToken())))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/public/locations/resolve").param("token", second.qrToken())).andExpect(status().isOk());
        assertEquals(0, orderRepository.count(), "a replay of a rotated token must not persist an order");
    }

    @Test
    void deactivatedUmbrellaQrIsRejected() throws Exception {
        OrderDtos.LocationCreatedResponse umbrella = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        locationService.deactivate(umbrella.id());
        assertEquals(404, resolve(umbrella.qrToken()).status());
    }

    @Test
    void qrTokensAreHighEntropyAndUnique() {
        OrderDtos.LocationCreatedResponse a = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        OrderDtos.LocationCreatedResponse b = locationService.create("TEST-Umbrella-B", "UMBRELLA");
        assertNotEquals(a.qrToken(), b.qrToken());
        assertTrue(a.qrToken().length() >= 43, "256-bit URL-safe base64 token expected");
        assertTrue(a.qrToken().matches("[A-Za-z0-9_-]+"));
    }

    // ------------------------------------------------------------------ replay / abuse (documented gaps)

    @Test
    void qrTokenReplayIsUnlimitedAndOrderPostIsNotIdempotent() throws Exception {
        // SEC-03 / SEC-04: tokens are reusable until rotated and POST /api/orders has no idempotency key or rate limit.
        OrderDtos.LocationCreatedResponse umbrella = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/api/public/locations/resolve").param("token", umbrella.qrToken())).andExpect(status().isOk());
        }
        placeOrder(umbrella.qrToken());
        placeOrder(umbrella.qrToken());
        assertEquals(2, orderRepository.count(), "identical replayed POSTs create duplicate orders today");
    }

    @Test
    void anonymousOrderWithoutAnyQrIsAcceptedAndUnbound() throws Exception {
        // SEC-04: a QR is optional on POST /api/orders (legacy/table-code flow), so an order can be placed with no proof
        // of presence at an umbrella and with a free-text tableCode that impersonates one. Staff cannot tell it apart.
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableCode\":\"TEST-Umbrella-A\",\"items\":[{\"productId\":" + productId + ",\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.locationName").doesNotExist())
                .andExpect(jsonPath("$.tableCode").value("TEST-Umbrella-A"));
    }

    @Test
    void invalidTokenGuessingIsNotThrottledButAlwaysUniform() throws Exception {
        // SEC-05: no throttling. Guessing a 256-bit token is infeasible, so this is availability/log-noise risk only.
        String firstBody = null;
        for (int i = 0; i < 60; i++) {
            Resolved r = resolve("guess-" + i);
            assertEquals(404, r.status());
            if (firstBody == null) firstBody = r.message();
            assertEquals(firstBody, r.message(), "error message must not vary with the guess");
        }
    }

    @Test
    void adminLoginBruteForceIsNotLockedOut() throws Exception {
        // SEC-06: 25 wrong passwords still yield plain 401 and the real password still works (no lockout/throttle).
        Csrf c = csrf();
        for (int i = 0; i < 25; i++) {
            mvc.perform(post("/api/auth/login").session(c.session).header("X-XSRF-TOKEN", c.token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"admin\",\"password\":\"" + WRONG_PASSWORD + i + "\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").session(c.session).header("X-XSRF-TOKEN", c.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"" + ADMIN_PASSWORD + "\"}"))
                .andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ order tracking tokens

    @Test
    void trackingTokenWorksOnlyForItsOwnOrderAndReturnsMinimalFields() throws Exception {
        OrderDtos.LocationCreatedResponse umbrella = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        PlacedOrder o = placeOrder(umbrella.qrToken());
        MvcResult r = mvc.perform(get("/api/orders/public/" + o.id + "/status").header("X-Order-Tracking-Token", o.trackingToken))
                .andExpect(status().isOk()).andReturn();
        assertEquals(List.of("createdAt", "id", "status", "updatedAt"), fieldNames(json.readTree(r.getResponse().getContentAsString())),
                "tracking must not expose items, note, table, location or totals");
    }

    @Test
    void trackingRejectsMissingWrongQueryParamAndOversizedCredentials() throws Exception {
        OrderDtos.LocationCreatedResponse umbrella = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        PlacedOrder o = placeOrder(umbrella.qrToken());
        String url = "/api/orders/public/" + o.id + "/status";
        mvc.perform(get(url)).andExpect(status().isNotFound());
        mvc.perform(get(url).header("X-Order-Tracking-Token", "")).andExpect(status().isNotFound());
        mvc.perform(get(url).header("X-Order-Tracking-Token", "wrong")).andExpect(status().isNotFound());
        mvc.perform(get(url).header("X-Order-Tracking-Token", "A".repeat(129))).andExpect(status().isNotFound());
        mvc.perform(get(url).param("token", o.trackingToken)).andExpect(status().isNotFound());
        mvc.perform(get(url).param("trackingToken", o.trackingToken)).andExpect(status().isNotFound());
    }

    @Test
    void expiredAndRevokedTrackingTokensAreRejected() throws Exception {
        OrderDtos.LocationCreatedResponse umbrella = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        PlacedOrder expired = placeOrder(umbrella.qrToken());
        PlacedOrder revoked = placeOrder(umbrella.qrToken());
        List<OrderTrackingToken> all = trackingTokens.findAll();
        for (OrderTrackingToken t : all) {
            if (t.getOrder().getId().equals(expired.id)) t.setExpiresAt(Instant.now().minusSeconds(1));
            if (t.getOrder().getId().equals(revoked.id)) t.setRevokedAt(Instant.now());
        }
        trackingTokens.saveAll(all);
        mvc.perform(get("/api/orders/public/" + expired.id + "/status").header("X-Order-Tracking-Token", expired.trackingToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/public/" + revoked.id + "/status").header("X-Order-Tracking-Token", revoked.trackingToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void trackingErrorsDoNotRevealWhetherAnOrderExists() throws Exception {
        OrderDtos.LocationCreatedResponse umbrella = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        PlacedOrder o = placeOrder(umbrella.qrToken());
        String wrongToken = mvc.perform(get("/api/orders/public/" + o.id + "/status").header("X-Order-Tracking-Token", "wrong"))
                .andReturn().getResponse().getContentAsString();
        String missingOrder = mvc.perform(get("/api/orders/public/" + (o.id + 1000) + "/status").header("X-Order-Tracking-Token", o.trackingToken))
                .andReturn().getResponse().getContentAsString();
        assertEquals(wrongToken, missingOrder);
    }

    // ------------------------------------------------------------------ cross-umbrella isolation

    @Test
    void umbrellaACannotReadUmbrellaBOrder() throws Exception {
        OrderDtos.LocationCreatedResponse a = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        OrderDtos.LocationCreatedResponse b = locationService.create("TEST-Umbrella-B", "UMBRELLA");
        PlacedOrder orderA = placeOrder(a.qrToken());
        PlacedOrder orderB = placeOrder(b.qrToken());
        // own order works
        mvc.perform(get("/api/orders/public/" + orderA.id + "/status").header("X-Order-Tracking-Token", orderA.trackingToken))
                .andExpect(status().isOk());
        // A's capability against B's order, and the reverse
        mvc.perform(get("/api/orders/public/" + orderB.id + "/status").header("X-Order-Tracking-Token", orderA.trackingToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/public/" + orderA.id + "/status").header("X-Order-Tracking-Token", orderB.trackingToken))
                .andExpect(status().isNotFound());
        // A's QR token against B's order
        mvc.perform(get("/api/orders/public/" + orderB.id + "/status").header("X-Order-Tracking-Token", a.qrToken()))
                .andExpect(status().isNotFound());
        // sequential order ids are guessable; enumeration without a token yields nothing
        for (long id = Math.min(orderA.id, orderB.id) - 2; id <= Math.max(orderA.id, orderB.id) + 2; id++) {
            mvc.perform(get("/api/orders/public/" + id + "/status")).andExpect(status().isNotFound());
        }
    }

    @Test
    void clientCannotRebindAnOrderToAnotherUmbrella() throws Exception {
        OrderDtos.LocationCreatedResponse a = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        OrderDtos.LocationCreatedResponse b = locationService.create("TEST-Umbrella-B", "UMBRELLA");
        String body = "{\"locationToken\":\"" + a.qrToken() + "\",\"tableCode\":\"TEST-Umbrella-B\",\"locationId\":" + b.id()
                + ",\"location\":{\"id\":" + b.id() + "},\"items\":[{\"productId\":" + productId + ",\"quantity\":1}]}";
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.locationName").value("TEST-Umbrella-A"));
    }

    @Test
    void ordersListAndStatusChangesStayAdminOnlyAndAdminSeesBothUmbrellas() throws Exception {
        OrderDtos.LocationCreatedResponse a = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        OrderDtos.LocationCreatedResponse b = locationService.create("TEST-Umbrella-B", "UMBRELLA");
        PlacedOrder orderA = placeOrder(a.qrToken());
        placeOrder(b.qrToken());
        mvc.perform(get("/api/orders")).andExpect(status().isForbidden());
        mvc.perform(put("/api/orders/" + orderA.id + "/status").contentType(MediaType.APPLICATION_JSON)
                        .header("X-Order-Tracking-Token", orderA.trackingToken).content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isForbidden());
        Admin admin = login();
        mvc.perform(get("/api/orders").session(admin.session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    // ------------------------------------------------------------------ CSRF on state-changing endpoints

    @Test
    void adminMutationsRequireCsrfEvenWithAnAuthenticatedSession() throws Exception {
        OrderDtos.LocationCreatedResponse a = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        PlacedOrder o = placeOrder(a.qrToken());
        Admin admin = login();
        Csrf foreign = csrf(); // a token that belongs to another session
        String[] badTokens = {null, "", "not-the-token", foreign.token};
        for (String bad : badTokens) {
            assertCsrfRejected(put("/api/orders/" + o.id + "/status").session(admin.session).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"PREPARING\"}"), bad);
            assertCsrfRejected(post("/api/admin/locations").session(admin.session).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"displayName\":\"x\"}"), bad);
            assertCsrfRejected(post("/api/admin/locations/" + a.id() + "/qr-token").session(admin.session), bad);
            assertCsrfRejected(delete("/api/admin/locations/" + a.id()).session(admin.session), bad);
        }
        // QR is still valid: none of the rejected calls rotated or deactivated it
        mvc.perform(get("/api/public/locations/resolve").param("token", a.qrToken())).andExpect(status().isOk());
        // control: the correct token is accepted
        mvc.perform(post("/api/admin/locations/" + a.id() + "/qr-token").session(admin.session).header("X-XSRF-TOKEN", admin.token))
                .andExpect(status().isOk());
    }

    @Test
    void adminEndpointsRejectAnonymousAndQrHoldersEvenWithCsrfToken() throws Exception {
        OrderDtos.LocationCreatedResponse a = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        Csrf anon = csrf(); // valid CSRF token, but no authentication
        mvc.perform(post("/api/admin/locations/" + a.id() + "/qr-token").session(anon.session).header("X-XSRF-TOKEN", anon.token))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/locations/" + a.id()).session(anon.session).header("X-XSRF-TOKEN", anon.token))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/locations").session(anon.session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/public/locations/resolve").param("token", a.qrToken())).andExpect(status().isOk());
    }

    @Test
    void loginAndLogoutRequireCsrfAndLogoutKillsTheSession() throws Exception {
        Csrf c = csrf();
        mvc.perform(post("/api/auth/login").session(c.session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"" + ADMIN_PASSWORD + "\"}"))
                .andExpect(status().isForbidden());
        Admin admin = login();
        mvc.perform(post("/api/auth/logout").session(admin.session)).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").session(admin.session).header("X-XSRF-TOKEN", admin.token))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/orders").session(admin.session)).andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ CORS

    @Test
    void corsRejectsUnlistedAndNullOriginsOnQrAndTrackingEndpoints() throws Exception {
        OrderDtos.LocationCreatedResponse a = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        PlacedOrder o = placeOrder(a.qrToken());
        for (String origin : new String[]{EVIL_ORIGIN, "null", "http://localhost:4200.evil.example", "http://localhost:4201"}) {
            mvc.perform(get("/api/public/locations/resolve").param("token", a.qrToken()).header("Origin", origin))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/api/orders/public/" + o.id + "/status").header("Origin", origin)
                            .header("X-Order-Tracking-Token", o.trackingToken))
                    .andExpect(status().isForbidden());
            mvc.perform(options("/api/orders/public/" + o.id + "/status").header("Origin", origin)
                            .header("Access-Control-Request-Method", "GET")
                            .header("Access-Control-Request-Headers", "X-Order-Tracking-Token"))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void corsAllowsOnlyTheExactConfiguredOriginAndNeverWildcard() throws Exception {
        OrderDtos.LocationCreatedResponse a = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        MvcResult r = mvc.perform(get("/api/public/locations/resolve").param("token", a.qrToken()).header("Origin", ALLOWED_ORIGIN))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED_ORIGIN))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
                .andReturn();
        assertNotEquals("*", r.getResponse().getHeader("Access-Control-Allow-Origin"));
        mvc.perform(options("/api/orders/public/1/status").header("Origin", ALLOWED_ORIGIN)
                        .header("Access-Control-Request-Method", "PATCH"))
                .andExpect(status().isForbidden());
        mvc.perform(options("/api/orders/public/1/status").header("Origin", ALLOWED_ORIGIN)
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "X-Evil-Header"))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ sensitive logging

    @Test
    void secretsAndTokensNeverAppearInApplicationLogs(CapturedOutput output) throws Exception {
        OrderDtos.LocationCreatedResponse a = locationService.create("TEST-Umbrella-A", "UMBRELLA");
        PlacedOrder o = placeOrder(a.qrToken());
        mvc.perform(get("/api/public/locations/resolve").param("token", a.qrToken()));
        mvc.perform(get("/api/orders/public/" + o.id + "/status").header("X-Order-Tracking-Token", o.trackingToken));
        mvc.perform(get("/api/orders/public/" + o.id + "/status").header("X-Order-Tracking-Token", "leaky-wrong-token-canary"));
        resolve("leaky-bad-qr-canary");
        Csrf c = csrf();
        mvc.perform(post("/api/auth/login").session(c.session).header("X-XSRF-TOKEN", c.token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"admin\",\"password\":\"" + WRONG_PASSWORD + "\"}"));
        Admin admin = login();
        mvc.perform(post("/api/admin/locations/" + a.id() + "/qr-token").session(admin.session).header("X-XSRF-TOKEN", admin.token));
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content("{malformed"));

        String logs = output.getAll();
        // MockHttpSession ids are short integers, so the session id is covered by the real-Tomcat/DEBUG probe instead.
        String[] secrets = {a.qrToken(), o.trackingToken, "leaky-wrong-token-canary", "leaky-bad-qr-canary",
                ADMIN_PASSWORD, WRONG_PASSWORD, c.token, admin.token};
        for (int i = 0; i < secrets.length; i++) {
            assertFalse(logs.contains(secrets[i]), "sensitive value #" + i + " leaked into logs");
        }
    }

    // ------------------------------------------------------------------ helpers

    private static final class PlacedOrder {
        final long id; final String trackingToken; final MvcResult result;
        PlacedOrder(long id, String trackingToken, MvcResult result) { this.id = id; this.trackingToken = trackingToken; this.result = result; }
    }

    /**
     * Resolve outcome as intended by the service layer. Over MockMvc an invalid token surfaces as an unhandled
     * OrderException (404 intended); over real HTTP it is a 500 (SEC-02, see QrResolveHttpContractTests).
     */
    private record Resolved(int status, String message) {}

    private Resolved resolve(String token) throws Exception {
        try {
            MvcResult r = mvc.perform(get("/api/public/locations/resolve").param("token", token)).andReturn();
            return new Resolved(r.getResponse().getStatus(), r.getResponse().getContentAsString());
        } catch (jakarta.servlet.ServletException e) {
            if (e.getCause() instanceof com.edsoft.ed.soft.order.OrderException oe) {
                return new Resolved(oe.getStatus().value(), oe.getMessage());
            }
            throw e;
        }
    }

    private String orderBody(String qr) {
        return "{\"locationToken\":\"" + qr + "\",\"items\":[{\"productId\":" + productId + ",\"quantity\":1}]}";
    }

    private PlacedOrder placeOrder(String qr) throws Exception {
        MvcResult r = mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(orderBody(qr)))
                .andExpect(status().isCreated()).andReturn();
        JsonNode n = json.readTree(r.getResponse().getContentAsString());
        return new PlacedOrder(n.get("id").asLong(), n.get("trackingToken").asText(), r);
    }

    private void assertCsrfRejected(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String token) throws Exception {
        if (token != null) req.header("X-XSRF-TOKEN", token);
        mvc.perform(req).andExpect(status().isForbidden());
    }

    private static List<String> fieldNames(JsonNode n) {
        List<String> names = new ArrayList<>();
        n.fieldNames().forEachRemaining(names::add);
        names.sort(String::compareTo);
        return names;
    }

    private static String abbreviate(String s) { return s.length() > 24 ? s.substring(0, 24) + "..." : s; }

    private record Csrf(MockHttpSession session, String token) {}
    private record Admin(MockHttpSession session, String token) {}

    private Csrf csrf() throws Exception {
        MvcResult r = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
        JsonNode n = json.readTree(r.getResponse().getContentAsString());
        return new Csrf((MockHttpSession) r.getRequest().getSession(false), n.get("token").asText());
    }

    private Admin login() throws Exception {
        Csrf c = csrf();
        ResultActions ra = mvc.perform(post("/api/auth/login").session(c.session).header("X-XSRF-TOKEN", c.token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin\",\"password\":\"" + ADMIN_PASSWORD + "\"}")).andExpect(status().isOk());
        MockHttpSession s = (MockHttpSession) ra.andReturn().getRequest().getSession(false);
        assertNotNull(s);
        // session id is rotated at login, so the CSRF token must be re-read for the authenticated session
        MvcResult t = mvc.perform(get("/api/auth/csrf").session(s)).andExpect(status().isOk()).andReturn();
        return new Admin(s, json.readTree(t.getResponse().getContentAsString()).get("token").asText());
    }
}
