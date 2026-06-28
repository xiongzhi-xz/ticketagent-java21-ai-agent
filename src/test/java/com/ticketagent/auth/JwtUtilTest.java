package com.ticketagent.auth;

import com.ticketagent.auth.util.JwtUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilTest {

    private static final String SECRET = "ticketagent-jwt-secret-key-for-testing-must-be-32-bytes!!";

    private JwtUtil createUtil(long expirationMs) {
        return new JwtUtil(SECRET, expirationMs);
    }

    @Test
    void generateToken_shouldReturnNonNull() {
        JwtUtil jwtUtil = createUtil(3600000L);
        String token = jwtUtil.generateToken(1L, "admin", "ADMIN");
        assertNotNull(token);
        assertFalse(token.isBlank());
    }

    @Test
    void parseToken_shouldExtractUserId() {
        JwtUtil jwtUtil = createUtil(3600000L);
        String token = jwtUtil.generateToken(42L, "testuser", "USER");
        assertEquals(42L, jwtUtil.getUserId(token));
    }

    @Test
    void parseToken_shouldExtractUsername() {
        JwtUtil jwtUtil = createUtil(3600000L);
        String token = jwtUtil.generateToken(1L, "agent01", "AGENT");
        assertEquals("agent01", jwtUtil.getUsername(token));
    }

    @Test
    void parseToken_shouldExtractRole() {
        JwtUtil jwtUtil = createUtil(3600000L);
        String token = jwtUtil.generateToken(1L, "admin", "ADMIN");
        assertEquals("ADMIN", jwtUtil.getRole(token));
    }

    @Test
    void isValid_shouldReturnTrueForFreshToken() {
        JwtUtil jwtUtil = createUtil(3600000L);
        String token = jwtUtil.generateToken(1L, "user", "USER");
        assertTrue(jwtUtil.isValid(token));
    }

    @Test
    void isValid_shouldReturnFalseForExpiredToken() {
        JwtUtil jwtUtil = createUtil(0L);
        String token = jwtUtil.generateToken(1L, "user", "USER");
        assertFalse(jwtUtil.isValid(token));
    }

    @Test
    void isValid_shouldReturnFalseForTamperedToken() {
        JwtUtil jwtUtil = createUtil(3600000L);
        String token = jwtUtil.generateToken(1L, "user", "USER");
        assertFalse(jwtUtil.isValid(token + "tampered"));
    }
}
