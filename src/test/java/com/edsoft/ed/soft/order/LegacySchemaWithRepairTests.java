package com.edsoft.ed.soft.order;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Default config: the startup repair relaxes the legacy NOT NULL, so the anonymous order is created. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:legacyfixed;DB_CLOSE_DELAY=-1;MODE=PostgreSQL")
class LegacySchemaWithRepairTests extends LegacySchemaTestSupport {
    @Autowired JdbcTemplate jdbc;

    @Test
    void anonymousOrderWithoutTableCodeIsCreatedOnLegacySchema() throws Exception {
        HttpResponse<String> r = anonymousPost(product());
        assertEquals(201, r.statusCode(), r.body());
        assertTrue(r.body().contains("\"status\":\"NEW\""), r.body());
        assertEquals("YES", jdbc.queryForObject(
                "SELECT IS_NULLABLE FROM INFORMATION_SCHEMA.COLUMNS "
                        + "WHERE TABLE_NAME='CUSTOMER_ORDERS' AND COLUMN_NAME='TABLE_CODE'", String.class));
    }
}
