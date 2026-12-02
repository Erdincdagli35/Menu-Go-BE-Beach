package com.edsoft.ed.soft.order;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:fixtures;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=update",
        "app.security.admin.username=admin",
        "app.security.admin.password=StrongTestPassword123!",
        // Blank overrides so this test also passes on a machine that has Railway variables in its environment
        // (the guard itself is asserted in refusesToRunOnRailway).
        "RAILWAY_ENVIRONMENT=", "RAILWAY_ENVIRONMENT_ID=", "RAILWAY_ENVIRONMENT_NAME=", "RAILWAY_PROJECT_ID=",
        "RAILWAY_SERVICE_ID=", "RAILWAY_PUBLIC_DOMAIN=",
        "app.test-fixtures.enabled=true",
        "app.test-fixtures.frontend-base-url=http://localhost:4200"
})
@ActiveProfiles("test-fixtures")
class TestUmbrellaFixtureLoaderTests {
    @TempDir static Path dir;
    static Path out;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        out = dir.resolve("qr-links.txt");
        r.add("app.test-fixtures.output-file", out::toString);
    }

    @Autowired VenueLocationRepository locations;
    @Autowired LocationService locationService;
    @Autowired CustomerSessionService sessions;

    @Test
    void createsThreeActiveTestUmbrellasWhoseLinkedQrTokensWork() throws Exception {
        List<String> lines = Files.readAllLines(out);
        assertEquals(3, lines.size());
        for (int i = 0; i < 3; i++) {
            String name = TestUmbrellaFixtureLoader.NAMES.get(i);
            assertTrue(lines.get(i).startsWith(name + "  http://localhost:4200/menu/beach?spot="));
            String token = lines.get(i).substring(lines.get(i).indexOf("spot=") + 5);
            assertEquals(name, locationService.resolve(token).displayName());
            assertEquals(name, sessions.create(token).location().displayName());
        }
        assertEquals(3, locations.findAll().stream().filter(l -> l.getDisplayName().startsWith("TEST-U") && l.isActive()).count());
    }

    @Test
    void refusesToRunOnRailway() {
        assertThrows(IllegalStateException.class, () ->
                TestUmbrellaFixtureLoader.assertNotRailway(new MockEnvironment().withProperty("RAILWAY_ENVIRONMENT_NAME", "production")));
        assertThrows(IllegalStateException.class, () ->
                TestUmbrellaFixtureLoader.assertNotRailway(new MockEnvironment().withProperty("spring.datasource.url", "jdbc:postgresql://x.proxy.rlwy.net:1/db")));
        assertDoesNotThrow(() ->
                TestUmbrellaFixtureLoader.assertNotRailway(new MockEnvironment().withProperty("spring.datasource.url", "jdbc:postgresql://localhost:5432/menugo_test")));
    }
}
