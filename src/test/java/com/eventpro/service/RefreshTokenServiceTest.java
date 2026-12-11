package com.eventpro.service;

import com.eventpro.config.JwtProperties;
import com.eventpro.entity.auth.RefreshToken;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.User;
import com.eventpro.repository.RefreshTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {
    private static final String SECRET = "refresh-test-secret-at-least-32-byte";
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final long REFRESH_EXPIRATION_MS = 604_800_000L;

    @Mock
    private RefreshTokenRepository repository;

    private final JwtProperties properties =
            new JwtProperties(SECRET, 900_000L, REFRESH_EXPIRATION_MS);

    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        this.service = new RefreshTokenService(
                this.repository, this.properties, Clock.fixed(NOW, ZoneId.of("UTC")));
    }

    @Test
    void issueStoresOnlyTheHash() {
        when(this.repository.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));
        User user = this.user();

        String rawToken = this.service.issue(user);

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(this.repository).save(captor.capture());
        RefreshToken saved = captor.getValue();

        assertEquals(RefreshTokenService.hash(rawToken), saved.getTokenHash());
        assertNotEquals(rawToken, saved.getTokenHash());
        assertEquals(64, saved.getTokenHash().length());
        assertFalse(saved.getTokenHash().contains("="));
        assertFalse(saved.isRevoked());
        assertEquals(NOW, saved.getCreationDate());
        assertEquals(NOW.plusMillis(REFRESH_EXPIRATION_MS), saved.getExpiryDate());
        assertSame(user, saved.getUser());
    }

    @Test
    void rawTokenIsBase64UrlWithoutPadding() {
        when(this.repository.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));

        String rawToken = this.service.issue(this.user());

        assertFalse(rawToken.contains("+"));
        assertFalse(rawToken.contains("/"));
        assertFalse(rawToken.contains("="));
        assertEquals(86, rawToken.length());
    }

    @Test
    void rotateRevokesTheOldRowAndIssuesANewToken() {
        RefreshToken existing = this.token(RefreshTokenService.hash("old-token"), false, NOW.plusSeconds(60));
        when(this.repository.findWithLockByTokenHash(RefreshTokenService.hash("old-token")))
                .thenReturn(Optional.of(existing));
        when(this.repository.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RefreshTokenService.RotatedToken rotated = this.service.rotate("old-token");

        assertTrue(existing.isRevoked());
        assertNotEquals("old-token", rotated.rawToken());
        assertEquals(RefreshTokenService.hash(rotated.rawToken()), this.lastSavedHash());
        assertSame(existing.getUser(), rotated.user());
    }

    @Test
    void reuseOfARevokedTokenThrows() {
        RefreshToken existing = this.token(RefreshTokenService.hash("revoked-token"), true, NOW.plusSeconds(60));
        when(this.repository.findWithLockByTokenHash(RefreshTokenService.hash("revoked-token")))
                .thenReturn(Optional.of(existing));

        assertThrows(BadCredentialsException.class, () -> this.service.rotate("revoked-token"));
    }

    @Test
    void expiredTokenThrows() {
        RefreshToken existing = this.token(RefreshTokenService.hash("expired-token"), false, NOW.minusSeconds(1));
        when(this.repository.findWithLockByTokenHash(RefreshTokenService.hash("expired-token")))
                .thenReturn(Optional.of(existing));

        assertThrows(BadCredentialsException.class, () -> this.service.rotate("expired-token"));
    }

    @Test
    void unknownTokenThrowsOnRotation() {
        when(this.repository.findWithLockByTokenHash(RefreshTokenService.hash("unknown")))
                .thenReturn(Optional.empty());

        assertThrows(BadCredentialsException.class, () -> this.service.rotate("unknown"));
    }

    @Test
    void revokeIsIdempotent() {
        RefreshToken existing = this.token(RefreshTokenService.hash("raw"), false, NOW.plusSeconds(60));
        when(this.repository.findWithLockByTokenHash(RefreshTokenService.hash("raw")))
                .thenReturn(Optional.of(existing));

        assertDoesNotThrow(() -> this.service.revoke("raw"));
        assertTrue(existing.isRevoked());
        assertDoesNotThrow(() -> this.service.revoke("raw"));

        when(this.repository.findWithLockByTokenHash(RefreshTokenService.hash("ghost")))
                .thenReturn(Optional.empty());
        assertDoesNotThrow(() -> this.service.revoke("ghost"));
    }

    private String lastSavedHash() {
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(this.repository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        return captor.getValue().getTokenHash();
    }

    private RefreshToken token(String tokenHash, boolean revoked, Instant expiryDate) {
        return RefreshToken.builder()
                .tokenHash(tokenHash)
                .user(this.user())
                .expiryDate(expiryDate)
                .revoked(revoked)
                .creationDate(NOW)
                .build();
    }

    private User user() {
        return Client.builder()
                .name("Client")
                .email("client@example.com")
                .password("irrelevant-hash")
                .phone("+212600000000")
                .build();
    }
}
