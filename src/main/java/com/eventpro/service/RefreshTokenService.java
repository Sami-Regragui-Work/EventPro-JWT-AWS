package com.eventpro.service;

import com.eventpro.config.JwtProperties;
import com.eventpro.entity.auth.RefreshToken;
import com.eventpro.entity.users.User;
import com.eventpro.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

@Service
@RequiredArgsConstructor
@Transactional(rollbackFor = Exception.class)
public class RefreshTokenService {
    private static final int TOKEN_BYTES = 64;

    private final RefreshTokenRepository repository;
    private final JwtProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    /**
     * Creates a new random token (64 bytes, base64url, no padding), stores its SHA-256 hash, returns the raw value.
     */
    public String issue(User user) {
        byte[] bytes = new byte[TOKEN_BYTES];
        this.random.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = this.clock.instant();

        RefreshToken token = RefreshToken.builder()
                .tokenHash(RefreshTokenService.hash(rawToken))
                .user(user)
                .expiryDate(now.plusMillis(this.properties.refreshExpirationMs()))
                .revoked(false)
                .creationDate(now)
                .build();
        this.repository.save(token);

        return rawToken;
    }

    /**
     * Rotation. Locks the row. If the token is unknown, expired, or revoked, throws BadCredentialsException.
     * Marks the old row revoked, issues a new one, returns the new raw token.
     */
    public RotatedToken rotate(String rawToken) {
        RefreshToken token = this.repository.findWithLockByTokenHash(RefreshTokenService.hash(rawToken))
                .orElseThrow(() -> new BadCredentialsException("Invalid refresh token"));

        if (!token.isUsableAt(this.clock.instant())) {
            throw new BadCredentialsException("Invalid refresh token");
        }

        token.setRevoked(true);
        String newRawToken = this.issue(token.getUser());

        return new RotatedToken(newRawToken, token.getUser());
    }

    /**
     * Revokes the given token. Unknown or already revoked tokens are a silent no-op (logout is idempotent).
     */
    public void revoke(String rawToken) {
        this.repository.findWithLockByTokenHash(RefreshTokenService.hash(rawToken))
                .ifPresent(token -> token.setRevoked(true));
    }

    static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    public record RotatedToken(String rawToken, User user) {
    }
}
