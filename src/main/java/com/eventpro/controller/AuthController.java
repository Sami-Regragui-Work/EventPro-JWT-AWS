package com.eventpro.controller;

import com.eventpro.dto.response.auth.AuthenticatedUserResponse;
import com.eventpro.security.CurrentUser;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(ApiPaths.AUTH)
public class AuthController {

    @GetMapping("/me")
    public AuthenticatedUserResponse me(CurrentUser currentUser, Authentication authentication) {
        List<String> authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();

        return AuthenticatedUserResponse.builder()
                .id(currentUser.id())
                .name(currentUser.name())
                .email(currentUser.email())
                .role(currentUser.role().name())
                .authorities(authorities)
                .build();
    }
}
