package com.edsoft.ed.soft.order;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Repair disabled = the deployed situation. A database failure must surface as 500; it must not be
 * rewritten into an anonymous-looking 403 by the security chain's /error dispatch (the reported symptom).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:legacybroken;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "app.schema.relax-table-code=false"})
class LegacySchemaWithoutRepairTests extends LegacySchemaTestSupport {
    @Test
    void databaseFailureIsReportedAs500NotMaskedAs403() throws Exception {
        HttpResponse<String> r = anonymousPost(product());
        assertEquals(500, r.statusCode(), "403 means /error is denied for anonymous; body=" + r.body());
    }
}
