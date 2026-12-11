package com.eventpro.security;

import com.eventpro.entity.users.User;

public final class TestTokens {
    private TestTokens() {
    }

    public static String accessTokenFor(JwtService jwtService, User user) {
        return jwtService.generateAccessToken(new EventProUserDetails(user));
    }
}
