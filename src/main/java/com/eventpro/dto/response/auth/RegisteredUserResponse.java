package com.eventpro.dto.response.auth;

import com.eventpro.security.Role;
import lombok.Builder;
import lombok.Getter;

@Getter @Builder
public class RegisteredUserResponse {
    private final Long id;
    private final String name;
    private final String email;
    private final Role role;
}
