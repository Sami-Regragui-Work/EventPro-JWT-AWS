package com.eventpro.security;

public record CurrentUser(Long id, String email, String name, Role role) {
    public boolean isAdmin() {
        return this.role == Role.ADMIN;
    }
}
