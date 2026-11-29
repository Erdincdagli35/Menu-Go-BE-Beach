package com.edsoft.ed.soft.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CorsOriginValidationTests {

    @Test
    void acceptsExactOriginsAndTrimsWhitespace() {
        assertEquals(List.of("http://localhost:4200", "https://menu.example.com"),
                WebConfig.parseAllowedOrigins(" http://localhost:4200 , https://menu.example.com ,"));
    }

    @Test
    void rejectsWildcardsPathsAndNonHttpSchemes() {
        for (String bad : List.of("*", "https://*.example.com", "https://example.com/", "https://example.com/app",
                "ftp://example.com", "example.com", "null", "https://a.example.com,*")) {
            assertThrows(IllegalStateException.class, () -> WebConfig.parseAllowedOrigins(bad), bad);
        }
    }
}
