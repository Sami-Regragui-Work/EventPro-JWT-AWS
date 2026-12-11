package com.eventpro.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component
public class CurrentUserResolver {

    public CurrentUser resolve(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof EventProUserDetails principal)) {
            throw new AccessDeniedException("You do not have permission to perform this action");
        }
        return new CurrentUser(principal.getId(), principal.getUsername(), principal.getName(), principal.getRole());
    }
}
