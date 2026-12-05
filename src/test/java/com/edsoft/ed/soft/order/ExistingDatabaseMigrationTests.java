package com.edsoft.ed.soft.order;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import javax.sql.DataSource;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The Railway situation: a database created by Hibernate ddl-auto=update from the first order feature
 * (customer_orders.table_code NOT NULL, one existing order, NO flyway_schema_history). The application's own
 * Flyway configuration (application.yml) must baseline it, apply V1 (no-op) and V2, keep the data, and then
 * accept QR-session-authenticated orders without tableCode over a real HTTP connection.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:existing;DB_CLOSE_DELAY=-1;MODE=PostgreSQL")
@Import(ExistingDatabaseMigrationTests.LegacySchemaFirst.class)
class ExistingDatabaseMigrationTests extends LegacySchemaTestSupport {
    @Autowired JdbcTemplate jdbc;

    /** Creates the legacy schema before Flyway runs (Boot's sql-init would run after Flyway). */
    @TestConfiguration
    static class LegacySchemaFirst {
        @Bean
        FlywayMigrationStrategy legacySchemaThenMigrate(DataSource dataSource) {
            return (Flyway flyway) -> {
                new ResourceDatabasePopulator(new ClassPathResource("legacy-schema/customer_orders_not_null.sql"))
                        .execute(dataSource);
                flyway.migrate();
            };
        }
    }

    @Test
    void flywayBaselinesExistingDatabaseThenAppliesV1ThroughV12() {
        List<Map<String, Object>> history = jdbc.queryForList(
                "SELECT \"version\", \"type\", \"success\" FROM \"flyway_schema_history\" WHERE \"version\" IS NOT NULL ORDER BY \"installed_rank\"");
        assertEquals(List.of("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14"), history.stream().map(r -> String.valueOf(r.get("version"))).toList(), history.toString());
        assertEquals("BASELINE", history.get(0).get("type"));
        assertTrue(history.subList(1, history.size()).stream().allMatch(r -> "SQL".equals(r.get("type"))), history.toString());
        assertTrue(history.stream().allMatch(r -> Boolean.TRUE.equals(r.get("success"))), history.toString());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'VENUE_LOCATIONS'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'ORDER_TRACKING_TOKENS'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'ORDER_NOTIFICATION_READS'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'WAITER_ASSIGNMENT_STATE'", Integer.class));
    }


    @Test
    void tableCodeBecomesNullableAndExistingOrderIsPreserved() {
        assertTrue(SchemaAssertions.tableCodeNullable(jdbc));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM customer_orders WHERE table_code = 'T-LEGACY'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM customer_order_items WHERE product_name = 'Legacy item'", Integer.class));
    }

    @Test
    void qrSessionOrderWithoutTableCodeIsCreatedAfterMigration() throws Exception {
        HttpResponse<String> r = authenticatedPost(product());
        assertEquals(201, r.statusCode(), r.body());
        assertTrue(r.body().contains("\"status\":\"NEW\""), r.body());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM customer_orders WHERE table_code IS NULL", Integer.class));
    }
}
