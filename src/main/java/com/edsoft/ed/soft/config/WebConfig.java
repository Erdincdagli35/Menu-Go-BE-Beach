package com.edsoft.ed.soft.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.util.Assert;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
public class WebConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService userDetailsService(
            PasswordEncoder passwordEncoder,
            @Value("${app.security.admin.username:}") String adminUsername,
            @Value("${app.security.admin.password:}") String adminPassword) {
        Assert.hasText(adminUsername, "ADMIN_USERNAME must be configured");
        Assert.hasText(adminPassword, "ADMIN_PASSWORD must be configured");
        return new InMemoryUserDetailsManager(User.withUsername(adminUsername)
                .password(passwordEncoder.encode(adminPassword))
                .roles("ADMIN")
                .build());
    }

    @Bean
    AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityContextRepository repository, CorsConfigurationSource corsConfigurationSource) throws Exception {
        HttpSessionCsrfTokenRepository csrfRepository = new HttpSessionCsrfTokenRepository();
        csrfRepository.setHeaderName("X-XSRF-TOKEN");
        CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();

        http.securityContext(context -> context.securityContextRepository(repository))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .csrf(csrf -> csrf.csrfTokenRepository(csrfRepository).csrfTokenRequestHandler(csrfHandler)
                        // Anonymous customers create orders from the QR menu; no session/credentials involved.
                        .ignoringRequestMatchers(org.springframework.security.web.util.matcher.AntPathRequestMatcher.antMatcher(HttpMethod.POST, "/api/orders"),
                                org.springframework.security.web.util.matcher.AntPathRequestMatcher.antMatcher(HttpMethod.POST, "/api/public/customer-sessions")))
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/csrf", "/api/auth/login", "/api/auth/staff/login").permitAll()
                        .requestMatchers("/api/auth/me").authenticated()
                        // Spring Boot forwards unhandled exceptions to /error (an ERROR dispatch that passes through
                        // this chain again). Without this, any 500 on a public endpoint is rewritten to an
                        // anonymous 403, hiding the real failure. /error only renders the error body.
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/menu/**", "/api/public/**", "/api/orders/public/**").permitAll()
                        .requestMatchers("/api/admin/notifications", "/api/admin/notifications/**").hasAnyRole("ADMIN", "MANAGER", "WAITER", "KITCHEN", "BAR")
                        .requestMatchers(HttpMethod.GET, "/api/admin/staff").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/admin/staff").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(HttpMethod.PUT, "/api/admin/staff/*/locations/*/role").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers(HttpMethod.GET, "/api/orders/preparation").hasAnyRole("ADMIN", "MANAGER", "KITCHEN", "BAR")
                        .requestMatchers(HttpMethod.PUT, "/api/orders/*/preparation/*/status").hasAnyRole("ADMIN", "KITCHEN", "BAR")
                        .requestMatchers(HttpMethod.GET, "/api/orders").hasAnyRole("ADMIN", "MANAGER", "WAITER")
                        .requestMatchers(HttpMethod.PUT, "/api/orders/*/status").hasAnyRole("ADMIN", "WAITER")
                        .requestMatchers(HttpMethod.POST, "/api/orders", "/api/public/customer-sessions").permitAll()
                        .anyRequest().hasRole("ADMIN"))
                .logout(logout -> logout.logoutUrl("/api/auth/logout")
                        .invalidateHttpSession(true).clearAuthentication(true)
                        .deleteCookies("JSESSIONID", "XSRF-TOKEN")
                        .logoutSuccessHandler((request, response, authentication) -> response.setStatus(204)));
        return http.build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins:http://localhost:4200,https://terasotelmenugo-beach-test.up.railway.app}") String allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = parseAllowedOrigins(allowedOrigins);
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Content-Type", "X-XSRF-TOKEN", "X-Requested-With", "Accept", "X-Order-Tracking-Token", "X-Customer-Session"));
        config.setExposedHeaders(List.of("X-XSRF-TOKEN"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    /**
     * Parses and validates the configured CORS origins. Credentials are enabled, so every entry must be an exact
     * http(s) origin (scheme://host[:port]); wildcards, paths and other schemes fail startup instead of silently
     * widening access.
     */
    static List<String> parseAllowedOrigins(String allowedOrigins) {
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim).filter(origin -> !origin.isEmpty()).toList();
        for (String origin : origins) {
            if (!origin.matches("^https?://[^/*\\s?#]+$")) {
                throw new IllegalStateException(
                        "Invalid app.cors.allowed-origins entry (exact http(s) origin required, no wildcard/path): " + origin);
            }
        }
        return origins;
    }
}
