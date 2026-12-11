package com.eventpro.dto.response.auth;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class AuthenticatedUserResponse {
    private final Long id;
    private final String name;
    private final String email;
    private final String role;
    private final List<String> authorities;
}
