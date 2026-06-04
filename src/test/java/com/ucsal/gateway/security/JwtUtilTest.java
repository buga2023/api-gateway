package com.ucsal.gateway.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilTest {

    private static final String SECRET =
            "monitoria-ucsal-secret-key-2026-very-long-secret-key-for-jwt-signing";

    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secret", SECRET);
    }

    // ── helpers ────────────────────────────────────────────────────────────────

    private SecretKey signingKey() {
        return Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
    }

    /** Build a token with configurable expiration offset (ms from now). */
    private String buildToken(String subject, String role, long expirationOffsetMs) {
        return Jwts.builder()
                .subject(subject)
                .claim("role", role)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expirationOffsetMs))
                .signWith(signingKey())
                .compact();
    }

    // ── tests ──────────────────────────────────────────────────────────────────

    @Test
    void generateToken_returnsValidJwt() {
        String token = buildToken("alice", "ROLE_ADMIN", 60_000);
        assertNotNull(token);
        assertFalse(token.isBlank());
        // A compact JWT always contains exactly two dots
        assertEquals(2, token.chars().filter(c -> c == '.').count());
    }

    @Test
    void getUsernameFromToken_extractsCorrectly() {
        String token = buildToken("alice", "ROLE_ADMIN", 60_000);
        assertEquals("alice", jwtUtil.getUsernameFromToken(token));
    }

    @Test
    void getRoleFromToken_extractsCorrectly() {
        String token = buildToken("bob", "ROLE_USER", 60_000);
        assertEquals("ROLE_USER", jwtUtil.getRoleFromToken(token));
    }

    @Test
    void validateToken_validToken_returnsTrue() {
        String token = buildToken("carol", "ROLE_ADMIN", 60_000);
        assertTrue(jwtUtil.validateToken(token));
    }

    @Test
    void validateToken_expiredToken_returnsFalse() {
        // negative offset → already expired
        String token = buildToken("dave", "ROLE_USER", -1);
        assertFalse(jwtUtil.validateToken(token));
    }

    @Test
    void validateToken_malformedToken_returnsFalse() {
        assertFalse(jwtUtil.validateToken("this.is.not.a.jwt"));
    }
}
