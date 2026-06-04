package com.ucsal.gateway.filter;

import com.ucsal.gateway.security.JwtUtil;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * Integration tests for {@link JwtGlobalFilter}.
 *
 * The gateway is started on a random port with the "test" profile
 * (application-test.yml disables Eureka and defines no downstream routes).
 *
 * Because no real upstreams exist the routed requests will end up as
 * 404 / 502 — that is fine. What we are verifying is whether the filter
 * allows or blocks the request (401 vs anything-but-401).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class JwtGlobalFilterTest {

    private static final String SECRET =
            "monitoria-ucsal-secret-key-2026-very-long-secret-key-for-jwt-signing";

    @Autowired
    private WebTestClient webTestClient;

    // ── helpers ────────────────────────────────────────────────────────────────

    private SecretKey signingKey() {
        return Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
    }

    private String validToken() {
        return Jwts.builder()
                .subject("testuser")
                .claim("role", "ROLE_ADMIN")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(signingKey())
                .compact();
    }

    // ── tests ──────────────────────────────────────────────────────────────────

    /**
     * Public path (/api/auth/**) must be let through by the JWT filter even
     * without an Authorization header. The request may receive any status
     * except 401 (there is no upstream, so 404 / 502 are acceptable).
     */
    @Test
    void publicPath_noToken_passesThrough() {
        webTestClient.post()
                .uri("/api/auth/login")
                .exchange()
                .expectStatus().value(status -> {
                    // The filter must NOT return 401; upstream absence → 404/502 is fine
                    assert status != 401
                            : "Expected filter to pass public path, but got 401";
                });
    }

    /**
     * A protected path without any Authorization header must be rejected
     * immediately by the JWT filter with HTTP 401.
     */
    @Test
    void protectedPath_noToken_returns401() {
        webTestClient.get()
                .uri("/api/escolas")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    /**
     * A protected path with a valid JWT must pass through the filter.
     * The upstream does not exist in the test profile so a 404 / 502 is expected,
     * but NOT a 401 (which would mean the filter blocked it).
     */
    @Test
    void protectedPath_validToken_passesThrough() {
        webTestClient.get()
                .uri("/api/escolas")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken())
                .exchange()
                .expectStatus().value(status -> {
                    assert status != 401
                            : "Expected filter to pass valid token, but got 401";
                });
    }

    /**
     * A protected path with a malformed / invalid token must be rejected
     * by the JWT filter with HTTP 401.
     */
    @Test
    void protectedPath_invalidToken_returns401() {
        webTestClient.get()
                .uri("/api/escolas")
                .header(HttpHeaders.AUTHORIZATION, "Bearer totally.invalid.token")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    /**
     * The orchestrator endpoint (/api/dashboard) is handled by a local @RestController
     * in the gateway, not by a configured route. As a {@link org.springframework.web.server.WebFilter}
     * the JWT check still applies, so an unauthenticated call must return 401.
     */
    @Test
    void dashboardEndpoint_noToken_returns401() {
        webTestClient.get()
                .uri("/api/dashboard/stats")
                .exchange()
                .expectStatus().isUnauthorized();
    }
}
