package com.edsoft.ed.soft.order;

import com.edsoft.ed.soft.model.BeachCategory;
import com.edsoft.ed.soft.model.BeachMenuItems;
import com.edsoft.ed.soft.model.MenuItemTranslation;
import com.edsoft.ed.soft.repository.MenuRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:order-rate-limit;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=update",
        "app.security.admin.username=admin",
        "app.security.admin.password=StrongTestPassword123!",
        "app.cors.allowed-origins=http://localhost:4200",
        "app.orders.rate-limit.max-requests=2",
        "app.orders.rate-limit.window-seconds=60",
        "server.servlet.session.cookie.secure=false"
})
@AutoConfigureMockMvc
class OrderRateLimitIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired MenuRepository menuRepository;
    @Autowired LocationService locationService;
    @Autowired CustomerSessionService customerSessionService;
    @Autowired CustomerSessionRepository customerSessionRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired JdbcTemplate jdbc;

    private Long productId;
    private String customerSessionToken;
    private Long customerSessionId;

    @BeforeEach
    void setUp() {
        orderRepository.deleteAll();
        BeachMenuItems product = new BeachMenuItems();
        product.setBeachCategory(BeachCategory.HotDrinks);
        product.setPrice(new BigDecimal("10.00"));
        product.setOutOfStock(false);
        MenuItemTranslation translation = new MenuItemTranslation();
        translation.setLang("TR");
        translation.setName("Çay");
        translation.setDescription("Test ürünü");
        translation.setMenuItem(product);
        product.setTranslations(new ArrayList<>(List.of(translation)));
        productId = menuRepository.save(product).getId();

        OrderDtos.LocationCreatedResponse location = locationService.create("RATE-LIMIT-TEST", "UMBRELLA");
        customerSessionToken = customerSessionService.create(location.qrToken()).sessionToken();
        customerSessionId = customerSessionRepository
                .findByTokenHashAndRevokedAtIsNull(OrderTokenSupport.hash(customerSessionToken))
                .orElseThrow().getId();
    }

    @Test
    void limitsOrdersPerVerifiedSessionAndReturnsRetryAfter() throws Exception {
        String body = "{\"items\":[{\"productId\":" + productId + ",\"quantity\":1}]}";

        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSessionToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSessionToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/orders").header("X-Customer-Session", customerSessionToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.messages[0]").value(
                        "Too many orders from this customer session. Please wait before trying again."));

        assertEquals(2, orderRepository.count());
        assertEquals(2, jdbc.queryForObject(
                "SELECT request_count FROM customer_session_order_rate_limits WHERE customer_session_id = ?",
                Integer.class, customerSessionId));
    }
}
