package com.eventpro.security;

import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.Organizer;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EventProUserDetailsTest {

    @Test
    void exposesTheEntityIdentity() {
        Client client = Client.builder()
                .id(7L)
                .name("Amina")
                .email("amina@example.com")
                .password("hash")
                .build();

        EventProUserDetails details = new EventProUserDetails(client);

        assertEquals(7L, details.getId());
        assertEquals("Amina", details.getName());
        assertEquals("amina@example.com", details.getEmail());
        assertEquals("amina@example.com", details.getUsername());
        assertEquals("hash", details.getPassword());
        assertEquals(Role.CLIENT, details.getRole());
    }

    @Test
    void grantsOnlyTheRoleAuthority() {
        Organizer organizer = Organizer.builder()
                .id(2L)
                .email("orga@example.com")
                .organisationName("EventPro")
                .build();

        List<String> authorities = new EventProUserDetails(organizer).getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();

        assertEquals(List.of("ROLE_ORGANIZER"), authorities);
    }
}
