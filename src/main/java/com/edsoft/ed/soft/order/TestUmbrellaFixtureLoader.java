package com.edsoft.ed.soft.order;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * NON-PRODUCTION fixture: creates the active test umbrellas TEST-U01..TEST-U03 with fresh QR tokens so the QR customer
 * journey can be tested end to end. Loaded only with the Spring profile {@code test-fixtures} AND
 * {@code app.test-fixtures.enabled=true}, and refuses to start when it detects a Railway runtime or a Railway database
 * host. No token is committed or logged: the QR links are written to a local file (default under target/, git-ignored).
 * Every start rotates the TEST-Uxx tokens (old QR codes stop working).
 */
@Component
@Profile("test-fixtures")
public class TestUmbrellaFixtureLoader implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(TestUmbrellaFixtureLoader.class);
    static final List<String> NAMES = List.of("TEST-U01 - Şemsiye 01", "TEST-U02 - Şemsiye 02", "TEST-U03 - Şemsiye 03");

    private final VenueLocationRepository locations;
    private final LocationService locationService;
    private final TransactionTemplate tx;
    private final Environment env;
    private final boolean enabled;
    private final String frontendBaseUrl;
    private final String outputFile;

    public TestUmbrellaFixtureLoader(VenueLocationRepository locations, LocationService locationService,
                                     TransactionTemplate tx, Environment env,
                                     @Value("${app.test-fixtures.enabled:false}") boolean enabled,
                                     @Value("${app.test-fixtures.frontend-base-url:http://localhost:4200}") String frontendBaseUrl,
                                     @Value("${app.test-fixtures.output-file:target/test-fixtures/test-umbrella-qr-links.txt}") String outputFile) {
        this.locations = locations;
        this.locationService = locationService;
        this.tx = tx;
        this.env = env;
        this.enabled = enabled;
        this.frontendBaseUrl = frontendBaseUrl;
        this.outputFile = outputFile;
    }

    @Override
    public void run(String... args) throws IOException {
        if (!enabled) {
            log.info("test-fixtures profile active but app.test-fixtures.enabled is not true: no fixtures created");
            return;
        }
        assertNotRailway(env);
        List<String> lines = new ArrayList<>();
        for (String name : NAMES) {
            OrderDtos.LocationCreatedResponse created = tx.execute(status -> {
                VenueLocation l = locations.findFirstByDisplayName(name).orElseGet(() -> {
                    VenueLocation n = new VenueLocation();
                    n.setDisplayName(name);
                    n.setLocationType("UMBRELLA");
                    n.setCreatedAt(Instant.now());
                    return locations.save(n);
                });
                l.setActive(true);
                return locationService.rotate(l.getId());
            });
            lines.add(name + "  " + frontendBaseUrl + "/menu/beach?spot=" + created.qrToken());
        }
        Path out = Path.of(outputFile);
        if (out.getParent() != null) Files.createDirectories(out.getParent());
        Files.write(out, lines);
        log.info("Created/rotated {} TEST umbrellas; QR links written to {} (not logged)", NAMES.size(), out.toAbsolutePath());
    }

    /** Fails closed: any sign of a Railway runtime or Railway-hosted database aborts the fixture (and startup). */
    static void assertNotRailway(Environment env) {
        for (String key : List.of("RAILWAY_ENVIRONMENT", "RAILWAY_ENVIRONMENT_ID", "RAILWAY_ENVIRONMENT_NAME",
                "RAILWAY_PROJECT_ID", "RAILWAY_SERVICE_ID", "RAILWAY_PUBLIC_DOMAIN")) {
            if (env.getProperty(key) != null && !env.getProperty(key).isBlank()) {
                throw new IllegalStateException("Test fixtures refuse to run on Railway (" + key + " is set)");
            }
        }
        String url = String.valueOf(env.getProperty("spring.datasource.url", "")).toLowerCase();
        if (url.contains("railway") || url.contains("rlwy.net") || url.contains("proxy.rlwy")) {
            throw new IllegalStateException("Test fixtures refuse to run against a Railway database");
        }
    }
}
