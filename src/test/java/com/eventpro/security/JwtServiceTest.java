package com.eventpro.security;

import com.eventpro.config.JwtProperties;
import com.eventpro.entity.users.Client;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {
    private static final String SECRET = "unit-test-jwt-secret-at-least-32-bytes";
    private static final String OTHER_SECRET = "another-unit-test-secret-at-least-32b";
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final ZoneId ZONE = ZoneId.of("UTC");
    private static final long ACCESS_EXPIRATION_MS = 900_000L;

    private final JwtProperties properties =
            new JwtProperties(SECRET, ACCESS_EXPIRATION_MS, 604_800_000L);

    @Test
    void tokenCarriesSubjectEmailAndRole() {
        String token = this.serviceAt(NOW).generateAccessToken(this.principal());

        Claims claims = Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .clock(() -> java.util.Date.from(NOW))
                .build()
                .parseSignedClaims(token)
                .getPayload();

        assertEquals("42", claims.getSubject());
        assertEquals("amina@example.com", claims.get("email", String.class));
        assertEquals("CLIENT", claims.get("role", String.class));
    }

    @Test
    void headerIsPinnedToHs256() {
        String token = this.serviceAt(NOW).generateAccessToken(this.principal());

        String header = new String(
                Base64.getUrlDecoder().decode(token.split("\\.")[0]), StandardCharsets.UTF_8);

        assertTrue(header.contains("\"alg\":\"HS256\""), header);
    }

    @Test
    void validTokenIsAccepted() {
        String token = this.serviceAt(NOW).generateAccessToken(this.principal());

        Optional<Long> userId = this.serviceAt(NOW).extractUserId(token);

        assertEquals(Optional.of(42L), userId);
    }

    @Test
    void expiredTokenIsRejected() {
        String token = this.serviceAt(NOW).generateAccessToken(this.principal());

        Optional<Long> userId = this.serviceAt(NOW.plusMillis(ACCESS_EXPIRATION_MS + 1))
                .extractUserId(token);

        assertTrue(userId.isEmpty());
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        JwtProperties otherProperties = new JwtProperties(OTHER_SECRET, ACCESS_EXPIRATION_MS, 604_800_000L);
        String token = this.serviceAt(NOW).generateAccessToken(this.principal());

        Optional<Long> userId = new JwtService(otherProperties, Clock.fixed(NOW, ZONE))
                .extractUserId(token);

        assertTrue(userId.isEmpty());
    }

    @Test
    void unsignedTokenWithAlgNoneIsRejected() {
        String unsignedToken = Jwts.builder()
                .subject("42")
                .claim("email", "amina@example.com")
                .claim("role", "CLIENT")
                .compact();

        Optional<Long> userId = this.serviceAt(NOW).extractUserId(unsignedToken);

        assertTrue(userId.isEmpty());
    }

    @Test
    void garbageInputReturnsEmptyWithoutThrowing() {
        JwtService service = this.serviceAt(NOW);

        assertFalse(service.extractUserId("not-a-jwt").isPresent());
        assertFalse(service.extractUserId("").isPresent());
        assertFalse(service.extractUserId("a.b.c").isPresent());
        assertFalse(service.extractUserId(null).isPresent());
    }

    private JwtService serviceAt(Instant instant) {
        return new JwtService(this.properties, Clock.fixed(instant, ZONE));
    }

    private EventProUserDetails principal() {
        Client client = Client.builder()
                .id(42L)
                .name("Amina Karimi")
                .email("amina@example.com")
                .password("irrelevant-hash")
                .phone("+212600000000")
                .build();
        return new EventProUserDetails(client);
    }
}
