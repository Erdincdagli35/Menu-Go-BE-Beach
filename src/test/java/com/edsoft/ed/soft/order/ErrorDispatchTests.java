package com.edsoft.ed.soft.order;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Flyway disabled and the legacy NOT NULL schema in place = the deployed failure. A database error must reach
 * the client as 500 after a valid QR session passes authorization; it must not be rewritten into an anonymous-looking 403 by the security chain's /error
 * dispatch (the symptom that was reported as "session not authorized").
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:errordispatch;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.flyway.enabled=false"})
@TestPropertySource(properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:legacy-schema/customer_orders_not_null.sql"})
class ErrorDispatchTests extends LegacySchemaTestSupport {
    @Test
    void databaseFailureIsReportedAs500NotMaskedAs403() throws Exception {
        HttpResponse<String> r = authenticatedPost(product());
        assertEquals(500, r.statusCode(), "403 means /error is denied for anonymous; body=" + r.body());
    }
}
