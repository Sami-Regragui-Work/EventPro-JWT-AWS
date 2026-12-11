package com.eventpro.controller;

import com.eventpro.dto.request.auth.LoginRequest;
import com.eventpro.dto.request.auth.RefreshRequest;
import com.eventpro.dto.response.auth.TokenResponse;
import com.eventpro.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiPaths.AUTH)
@RequiredArgsConstructor
public class AuthTokenController {
    private final AuthService authService;

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest dto) {
        return this.authService.login(dto.getEmail(), dto.getPassword());
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest dto) {
        return this.authService.refresh(dto.getRefreshToken());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest dto) {
        this.authService.logout(dto.getRefreshToken());
        return ResponseEntity.noContent().build();
    }
}
