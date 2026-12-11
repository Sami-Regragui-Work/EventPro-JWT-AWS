package com.eventpro.service;

import com.eventpro.config.JwtProperties;
import com.eventpro.dto.response.auth.TokenResponse;
import com.eventpro.entity.users.User;
import com.eventpro.repository.UserRepository;
import com.eventpro.security.EventProUserDetails;
import com.eventpro.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(rollbackFor = Exception.class)
public class AuthService {
    private static final String TOKEN_TYPE = "Bearer";

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final UserRepository userRepository;
    private final JwtProperties properties;

    public TokenResponse login(String email, String password) {
        Authentication authentication = this.authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(email, password));
        EventProUserDetails principal = (EventProUserDetails) authentication.getPrincipal();
        User user = this.userRepository.findById(principal.getId())
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

        return this.tokenResponse(principal, this.refreshTokenService.issue(user));
    }

    public TokenResponse refresh(String rawRefreshToken) {
        RefreshTokenService.RotatedToken rotated = this.refreshTokenService.rotate(rawRefreshToken);
        EventProUserDetails principal = new EventProUserDetails(rotated.user());

        return this.tokenResponse(principal, rotated.rawToken());
    }

    public void logout(String rawRefreshToken) {
        this.refreshTokenService.revoke(rawRefreshToken);
    }

    private TokenResponse tokenResponse(EventProUserDetails principal, String refreshToken) {
        return TokenResponse.builder()
                .accessToken(this.jwtService.generateAccessToken(principal))
                .refreshToken(refreshToken)
                .tokenType(TOKEN_TYPE)
                .expiresIn(this.properties.accessExpirationMs() / 1000)
                .build();
    }
}
