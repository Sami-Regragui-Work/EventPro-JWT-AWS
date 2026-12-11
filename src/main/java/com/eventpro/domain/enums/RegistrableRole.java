package com.eventpro.domain.enums;

/**
 * Roles a visitor may choose at registration. ADMIN and AGENT_CONTROLE are
 * intentionally absent so Jackson rejects them instead of the service.
 */
public enum RegistrableRole {
    CLIENT,
    ORGANIZER
}
