package com.edsoft.ed.soft.order;

import com.edsoft.ed.soft.model.BeachCategory;
import com.edsoft.ed.soft.model.BeachMenuItems;
import com.edsoft.ed.soft.model.MenuItemTranslation;
import com.edsoft.ed.soft.repository.MenuRepository;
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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Empty database with production settings: V1 through V13 run in order without a baseline row.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:fresh;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=update",
        "app.orders.require-customer-session=false",
        "app.security.admin.username=admin",
        "app.security.admin.password=StrongTestPassword123!",
        "app.cors.allowed-origins=http://localhost:4200",
        "server.servlet.session.cookie.secure=false"
})
@AutoConfigureMockMvc
class FreshDatabaseMigrationTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired MenuRepository menuRepository;
    @Autowired LocationService locationService;
    @Autowired CustomerSessionService customerSessionService;

    @Test
    void emptyDatabaseRunsAllMigrationsWithoutBaseline() {
        List<Map<String, Object>> history = jdbc.queryForList(
                "SELECT \"version\", \"type\", \"success\" FROM \"flyway_schema_history\" WHERE \"version\" IS NOT NULL ORDER BY \"installed_rank\"");
        assertEquals(List.of("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14"), history.stream().map(r -> String.valueOf(r.get("version"))).toList(), history.toString());
        assertTrue(history.stream().allMatch(r -> "SQL".equals(r.get("type")) && Boolean.TRUE.equals(r.get("success"))),
                history.toString());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'VENUE_LOCATIONS'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'ORDER_TRACKING_TOKENS'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'CUSTOMER_SESSIONS'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'STAFF_USERS'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'ORDER_NOTIFICATION_READS'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'WAITER_ASSIGNMENT_STATE'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'STAFF_USER_LOCATION_ROLES'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.CHECK_CONSTRAINTS WHERE CONSTRAINT_NAME = 'CK_STAFF_USER_LOCATION_ROLE'", Integer.class));
    }


    @Test
    void tableCodeIsNullableAndQrSessionOrderWorks() throws Exception {
        assertTrue(SchemaAssertions.tableCodeNullable(jdbc));
        BeachMenuItems p = new BeachMenuItems();
        p.setBeachCategory(BeachCategory.HotDrinks);
        p.setPrice(new BigDecimal("10.00"));
        p.setOutOfStock(false);
        MenuItemTranslation t = new MenuItemTranslation();
        t.setLang("TR"); t.setName("Cay"); t.setDescription("d"); t.setMenuItem(p);
        p.setTranslations(new ArrayList<>(List.of(t)));
        Long id = menuRepository.save(p).getId();

        OrderDtos.LocationCreatedResponse location = locationService.create("FRESH-DB-TEST", "UMBRELLA");
        String session = customerSessionService.create(location.qrToken()).sessionToken();
        mvc.perform(post("/api/orders").header("X-Customer-Session", session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productId\":" + id + ",\"quantity\":2}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tableCode").doesNotExist())
                .andExpect(jsonPath("$.totalAmount").value(20.00));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM order_notifications WHERE event_type = 'ORDER_ACCEPTED'", Integer.class));
        mvc.perform(get("/api/orders")).andExpect(status().isForbidden());
        mvc.perform(put("/api/orders/1/status").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PREPARING\"}"))
                .andExpect(status().isForbidden());
    }
}
