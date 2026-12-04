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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:orders;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=update",
        "app.orders.require-customer-session=false", // legacy bypass setting must not disable verified QR session binding
        "app.security.admin.username=admin",
        "app.security.admin.password=StrongTestPassword123!",
        "app.cors.allowed-origins=http://localhost:4200",
        "server.servlet.session.cookie.secure=false"
})
@AutoConfigureMockMvc
class OrderApiIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MenuRepository menuRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired LocationService locationService;
    @Autowired CustomerSessionService customerSessionService;
    String customerSessionToken;

    @Autowired org.springframework.transaction.support.TransactionTemplate tx;
    Long coffeeId;
    Long burgerId;
    Long soldOutId;

    @BeforeEach
    void seed() {
        orderRepository.deleteAll();
        coffeeId = product("Kahve", "Coffee", "12.50", false).getId();
        burgerId = product("Burger", "Burger", "100.00", false).getId();
        soldOutId = product("Bitti", "Sold out", "5.00", true).getId();
        OrderDtos.LocationCreatedResponse testLocation = locationService.create("ORDER-API-TEST", "UMBRELLA");
        customerSessionToken = customerSessionService.create(testLocation.qrToken()).sessionToken();
    }

    private BeachMenuItems product(String tr, String en, String price, boolean outOfStock) {
        BeachMenuItems p = new BeachMenuItems();
        p.setBeachCategory("Burger".equalsIgnoreCase(tr) ? BeachCategory.Burgers : BeachCategory.HotDrinks);
        p.setPrice(new BigDecimal(price));
        p.setOutOfStock(outOfStock);
        MenuItemTranslation a = new MenuItemTranslation();
        a.setLang("TR"); a.setName(tr); a.setDescription("d"); a.setMenuItem(p);
        MenuItemTranslation b = new MenuItemTranslation();
        b.setLang("EN"); b.setName(en); b.setDescription("d"); b.setMenuItem(p);
        p.setTranslations(new java.util.ArrayList<>(List.of(a, b)));
        return menuRepository.save(p);
    }

    private MockHttpServletRequestBuilder orderPost() {
        return post("/api/orders").header("X-Customer-Session", customerSessionToken);
    }

    private MvcResult place(String body) throws Exception {
        return mvc.perform(orderPost().contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
    }

    private String order(String table, String items) {
        return "{\"tableCode\":\"" + table + "\",\"items\":" + items + "}";
    }

    // ---- creation & totals ----

    @Test
    void publicCreateComputesTotalsServerSideAndSnapshotsProduct() throws Exception {
        String body = "{\"tableCode\":\"T-12\",\"lang\":\"EN\",\"total\":0.01,\"totalAmount\":0.01,"
                + "\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":2,\"price\":0.01,\"name\":\"hack\"},"
                + "{\"productId\":" + burgerId + ",\"quantity\":1,\"unitPrice\":1}]}";
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.tableCode").value("T-12"))
                .andExpect(jsonPath("$.totalAmount").value(125.00))
                .andExpect(jsonPath("$.items[0].productName").value("Coffee"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(12.50))
                .andExpect(jsonPath("$.items[0].lineTotal").value(25.00))
                .andExpect(jsonPath("$.items[1].lineTotal").value(100.00));
        assertEquals(1, orderRepository.count());
    }

    @Test
    void snapshotDoesNotChangeWhenProductIsLaterEdited() throws Exception {
        MvcResult r = place(order("A1", "[{\"productId\":" + coffeeId + ",\"quantity\":1}]"));
        assertEquals(201, r.getResponse().getStatus());
        Long id = json.readTree(r.getResponse().getContentAsString()).get("id").asLong();

        tx.executeWithoutResult(s -> {
            BeachMenuItems p = menuRepository.findById(coffeeId).orElseThrow();
            p.setPrice(new BigDecimal("99.00"));
            p.getTranslations().get(0).setName("Renamed");
            menuRepository.save(p);
        });

        tx.executeWithoutResult(s -> {
            CustomerOrder stored = orderRepository.findById(id).orElseThrow();
            assertEquals(0, new BigDecimal("12.50").compareTo(stored.getItems().get(0).getUnitPrice()));
            assertEquals("Kahve", stored.getItems().get(0).getProductName());
            assertEquals(0, new BigDecimal("12.50").compareTo(stored.getTotalAmount()));
        });
    }

    @Test
    void duplicateProductLinesAreMerged() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content(order("T1", "[{\"productId\":" + coffeeId + ",\"quantity\":2},{\"productId\":" + coffeeId + ",\"quantity\":3}]")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].quantity").value(5))
                .andExpect(jsonPath("$.totalAmount").value(62.50));
    }

    // ---- optional tableCode ----

    @Test
    void orderWithoutTableCodeIsCreated() throws Exception {
        String items = "[{\"productId\":" + coffeeId + ",\"quantity\":1}]";
        List<String> bodies = List.of("{\"items\":" + items + "}",
                "{\"tableCode\":null,\"items\":" + items + "}",
                "{\"tableCode\":\"  \",\"items\":" + items + "}",
                "{\"tableCode\":\"bad table!\",\"items\":" + items + "}");
        for (String b : bodies) {
            mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(b))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("NEW"));
        }
        assertEquals(4, orderRepository.count());
    }

    @Test
    void orderWithoutTableCodeIsListedForAdmin() throws Exception {
        place("{\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":1}]}");
        mvc.perform(get("/api/orders").session(login().session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].tableCode").doesNotExist());
    }

    // ---- validation ----

    @Test
    void invalidRequestsAreRejectedAndNothingIsPersisted() throws Exception {
        String c = String.valueOf(coffeeId);
        List<String> bad400 = List.of(
                order("T1", "[]"),
                order("T1", "null"),
                order("T1", "[{\"productId\":" + c + ",\"quantity\":0}]"),
                order("T1", "[{\"productId\":" + c + ",\"quantity\":-1}]"),
                order("T1", "[{\"productId\":" + c + ",\"quantity\":21}]"),
                order("T1", "[{\"productId\":" + c + ",\"quantity\":12},{\"productId\":" + c + ",\"quantity\":12}]"),
                order("T1", "[{\"productId\":" + c + "}]"),
                order("T1", "[{\"quantity\":1}]"),
                order("T1", "[null]"),
                order("T1", "[{\"productId\":" + c + ",\"quantity\":\"abc\"}]"),
                "{\"tableCode\":\"T1\",\"note\":\"" + "x".repeat(501) + "\",\"items\":[{\"productId\":" + c + ",\"quantity\":1}]}",
                "{not json",
                "[]"
        );
        for (String body : bad400) {
            mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.messages").isArray());
        }
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        assertEquals(0, orderRepository.count());
    }

    @Test
    void unknownAndUnavailableProductsAreRejected() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content(order("T1", "[{\"productId\":999999,\"quantity\":1}]")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.messages[0]").value("Product 999999 does not exist"));
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content(order("T1", "[{\"productId\":" + coffeeId + ",\"quantity\":1},{\"productId\":" + soldOutId + ",\"quantity\":1}]")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.messages[0]").value("Product " + soldOutId + " is not available"));
        assertEquals(0, orderRepository.count());
    }

    @Test
    void maximumQuantityIsAccepted() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content(order("T1", "[{\"productId\":" + coffeeId + ",\"quantity\":20}]")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(250.00));
    }

    // ---- authorization ----

    @Test
    void anonymousCannotListOrUpdate() throws Exception {
        mvc.perform(get("/api/orders")).andExpect(status().isForbidden());
        Csrf csrf = csrf();
        mvc.perform(put("/api/orders/1/status").session(csrf.session).header("X-XSRF-TOKEN", csrf.token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PREPARING\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanListFilterAndPage() throws Exception {
        place(order("T1", "[{\"productId\":" + coffeeId + ",\"quantity\":1}]"));
        place(order("T2", "[{\"productId\":" + burgerId + ",\"quantity\":1}]"));
        Admin admin = login();
        mvc.perform(get("/api/orders").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].tableCode").value("T2"))
                .andExpect(jsonPath("$.content[1].tableCode").value("T1"));
        mvc.perform(get("/api/orders").session(admin.session).param("status", "READY"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/orders").session(admin.session).param("size", "1"))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/orders").session(admin.session).param("status", "bogus"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/orders").session(admin.session).param("size", "1000"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/orders").session(admin.session).param("page", "x"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void statusUpdateRequiresAdminSessionAndCsrf() throws Exception {
        Long id = createOrderId();
        Admin admin = login();
        mvc.perform(put("/api/orders/" + id + "/status").session(admin.session)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PREPARING\"}"))
                .andExpect(status().isForbidden());
        assertEquals(OrderStatus.NEW, orderRepository.findById(id).orElseThrow().getStatus());

        mvc.perform(admin(put("/api/orders/" + id + "/preparation/BAR/status"), admin).content("{\"status\":\"preparing\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PREPARING"));
        assertEquals(OrderStatus.PREPARING, orderRepository.findById(id).orElseThrow().getStatus());
    }

    @Test
    void statusTransitionsAreEnforced() throws Exception {
        Long id = createOrderId();
        Admin admin = login();
        String url = "/api/orders/" + id + "/status";
        String stationUrl = "/api/orders/" + id + "/preparation/BAR/status";
        mvc.perform(admin(put(url), admin).content("{\"status\":\"DELIVERED\"}")).andExpect(status().isConflict());
        mvc.perform(admin(put(url), admin).content("{\"status\":\"PREPARING\"}")).andExpect(status().isConflict());
        mvc.perform(admin(put(stationUrl), admin).content("{\"status\":\"PREPARING\"}")).andExpect(status().isOk());
        mvc.perform(admin(put(stationUrl), admin).content("{\"status\":\"READY\"}")).andExpect(status().isOk());
        mvc.perform(admin(put(url), admin).content("{\"status\":\"DELIVERED\"}")).andExpect(status().isOk());
        mvc.perform(admin(put(url), admin).content("{\"status\":\"CANCELLED\"}")).andExpect(status().isConflict());
        mvc.perform(admin(put(stationUrl), admin).content("{\"status\":\"nope\"}")).andExpect(status().isBadRequest());
        mvc.perform(admin(put(stationUrl), admin).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(admin(put(stationUrl), admin).content("{bad")).andExpect(status().isBadRequest());
        mvc.perform(admin(put("/api/orders/999999/preparation/BAR/status"), admin).content("{\"status\":\"PREPARING\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void corsAllowsConfiguredOriginForOrders() throws Exception {
        mvc.perform(options("/api/orders/1/status").header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "PUT"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
        mvc.perform(options("/api/orders").header("Origin", "https://attacker.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    // ---- anonymous QR-menu contract (reported 403 regression) ----

    @Test
    void anonymousPostWithBrowserHeadersCreatesOrderWithoutSessionOrCookie() throws Exception {
        // exactly what the QR menu sends: JSON + allowed Origin, no cookie, no session, no CSRF header, no tableCode
        mvc.perform(post("/api/orders").header("Origin", "http://localhost:4200")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"))
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(request().sessionAttributeDoesNotExist("SPRING_SECURITY_CONTEXT"))
                .andExpect(jsonPath("$.status").value("NEW"));
        assertEquals(1, orderRepository.count());
    }

    @Test
    void anonymousStatusUpdateWithoutSessionOrCsrfIsForbidden() throws Exception {
        Long id = createOrderId();
        mvc.perform(put("/api/orders/" + id + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PREPARING\"}"))
                .andExpect(status().isForbidden());
        assertEquals(OrderStatus.NEW, orderRepository.findById(id).orElseThrow().getStatus());
    }

    @Test
    void csrfExemptionIsLimitedToPostOrders() throws Exception {
        // other state-changing routes stay protected without CSRF/auth
        mvc.perform(post("/api/orders/1/status").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/menu/create").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/orders/1")).andExpect(status().isForbidden());
        // admin session without CSRF token cannot PUT (covered in statusUpdateRequiresAdminSessionAndCsrf)
    }

    @Test
    void corsPreflightForPostOrdersIsAllowedOnlyForConfiguredOrigin() throws Exception {
        mvc.perform(options("/api/orders").header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"));
        mvc.perform(options("/api/orders/public/1/status").header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "x-order-tracking-token"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Headers", org.hamcrest.Matchers.containsString("x-order-tracking-token")));
        // actual POST from an origin outside the allow-list is rejected by CORS and persists nothing
        mvc.perform(post("/api/orders").header("Origin", "https://attacker.example")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":1}]}"))
                .andExpect(status().isForbidden());
        assertEquals(0, orderRepository.count());
    }


    // ---- additional validation and error-contract boundaries ----

    @Test
    void nullRequestBodyReturnsStructuredBadRequest() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.messages[0]").value("Request body is required"));
        assertEquals(0, orderRepository.count());
    }

    @Test
    void nonPositiveOrMissingProductIdsAreRejectedWithoutPersistence() throws Exception {
        List<String> invalidLines = List.of(
                "[{\"productId\":0,\"quantity\":1}]",
                "[{\"productId\":-7,\"quantity\":1}]",
                "[{\"productId\":null,\"quantity\":1}]"
        );
        for (String items : invalidLines) {
            mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                            .content(order("T1", items)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.messages").isArray());
        }
        assertEquals(0, orderRepository.count());
    }

    @Test
    void noteAndTableCodeLengthBoundariesAreNormalized() throws Exception {
        String note = "n".repeat(500);
        String tableCode = "T".repeat(40);
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableCode\":\"" + tableCode + "\",\"note\":\"" + note
                                + "\",\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tableCode").value("T".repeat(32)))
                .andExpect(jsonPath("$.note").value(note));

        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableCode\":\"  \",\"note\":\"  \",\"items\":[{\"productId\":"
                                + coffeeId + ",\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tableCode").doesNotExist())
                .andExpect(jsonPath("$.note").doesNotExist());
        assertEquals(2, orderRepository.count());
    }

    @Test
    void unsupportedContentTypeReturnsStructured415() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.TEXT_PLAIN)
                        .content("{\"items\":[{\"productId\":" + coffeeId + ",\"quantity\":1}]}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.messages[0]").value("Content-Type must be application/json"));
        assertEquals(0, orderRepository.count());
    }

    @Test
    void cancellationIsAllowedFromNewButTerminalOrdersCannotMoveAgain() throws Exception {
        Long id = createOrderId();
        Admin admin = login();
        String url = "/api/orders/" + id + "/status";

        mvc.perform(admin(put(url), admin).content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(admin(put(url), admin).content("{\"status\":\"PREPARING\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.messages").isArray());
        assertEquals(OrderStatus.CANCELLED, orderRepository.findById(id).orElseThrow().getStatus());
    }

    @Test
    void adminOrderListRejectsPaginationLowerAndUpperBoundaries() throws Exception {
        Admin admin = login();
        mvc.perform(get("/api/orders").session(admin.session).param("page", "-1"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/orders").session(admin.session).param("size", "0"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/orders").session(admin.session).param("size", "101"))
                .andExpect(status().isBadRequest());
    }


    @Test
    void mixedOrderCreatesIndependentBarAndKitchenQueuesAndAggregatesStatus() throws Exception {
        MvcResult created = place(order("MIXED", "[{\"productId\":" + coffeeId + ",\"quantity\":2},{\"productId\":" + burgerId + ",\"quantity\":1}]"));
        assertEquals(201, created.getResponse().getStatus());
        JsonNode response = json.readTree(created.getResponse().getContentAsString());
        Long orderId = response.get("id").asLong();
        assertEquals("BAR", response.get("items").get(0).get("preparationStation").asText());
        assertEquals("KITCHEN", response.get("items").get(1).get("preparationStation").asText());

        Admin admin = login();
        mvc.perform(get("/api/orders/preparation").session(admin.session).param("station", "BAR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].items.length()").value(1))
                .andExpect(jsonPath("$.content[0].items[0].productName").value("Kahve"));
        mvc.perform(get("/api/orders/preparation").session(admin.session).param("station", "KITCHEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].items.length()").value(1))
                .andExpect(jsonPath("$.content[0].items[0].productName").value("Burger"));

        mvc.perform(admin(put("/api/orders/" + orderId + "/preparation/BAR/status"), admin)
                        .content("{\"status\":\"PREPARING\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PREPARING"));
        assertEquals(OrderStatus.PREPARING, orderRepository.findById(orderId).orElseThrow().getStatus());

        mvc.perform(admin(put("/api/orders/" + orderId + "/preparation/BAR/status"), admin)
                        .content("{\"status\":\"READY\"}"))
                .andExpect(status().isOk());
        assertEquals(OrderStatus.PREPARING, orderRepository.findById(orderId).orElseThrow().getStatus());

        mvc.perform(admin(put("/api/orders/" + orderId + "/preparation/KITCHEN/status"), admin)
                        .content("{\"status\":\"PREPARING\"}"))
                .andExpect(status().isOk());
        mvc.perform(admin(put("/api/orders/" + orderId + "/preparation/KITCHEN/status"), admin)
                        .content("{\"status\":\"READY\"}"))
                .andExpect(status().isOk());
        assertEquals(OrderStatus.READY, orderRepository.findById(orderId).orElseThrow().getStatus());

        mvc.perform(admin(put("/api/orders/" + orderId + "/status"), admin)
                        .content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));
    }

    // ---- helpers ----

    private Long createOrderId() throws Exception {
        MvcResult r = place(order("T9", "[{\"productId\":" + coffeeId + ",\"quantity\":1}]"));
        return json.readTree(r.getResponse().getContentAsString()).get("id").asLong();
    }

    private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder b, Admin a) {
        return b.session(a.session).header("X-XSRF-TOKEN", a.token).contentType(MediaType.APPLICATION_JSON);
    }

    private record Csrf(MockHttpSession session, String token) {}
    private record Admin(MockHttpSession session, String token) {}

    private Csrf csrf() throws Exception {
        MvcResult r = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
        JsonNode n = json.readTree(r.getResponse().getContentAsString());
        return new Csrf((MockHttpSession) r.getRequest().getSession(false), n.get("token").asText());
    }

    private Admin login() throws Exception {
        Csrf c = csrf();
        MvcResult r = mvc.perform(post("/api/auth/login").session(c.session).header("X-XSRF-TOKEN", c.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"StrongTestPassword123!\"}"))
                .andExpect(status().isOk()).andReturn();
        MockHttpSession s = (MockHttpSession) r.getRequest().getSession(false);
        assertNotNull(s);
        return new Admin(s, c.token);
    }
}
