package com.eventpro.security;

import com.eventpro.entity.users.Administrator;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.ControlAgent;
import com.eventpro.entity.users.Organizer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RoleTest {

    @Test
    void ofMapsEachSubclassToItsRole() {
        assertEquals(Role.ADMIN, Role.of(Administrator.builder().build()));
        assertEquals(Role.ORGANIZER, Role.of(Organizer.builder().build()));
        assertEquals(Role.AGENT_CONTROLE, Role.of(ControlAgent.builder().build()));
        assertEquals(Role.CLIENT, Role.of(Client.builder().build()));
    }

    @Test
    void authorityUsesTheSpringPrefix() {
        assertEquals("ROLE_ADMIN", Role.ADMIN.authority());
        assertEquals("ROLE_ORGANIZER", Role.ORGANIZER.authority());
        assertEquals("ROLE_AGENT_CONTROLE", Role.AGENT_CONTROLE.authority());
        assertEquals("ROLE_CLIENT", Role.CLIENT.authority());
    }
}
