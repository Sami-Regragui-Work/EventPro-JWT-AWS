package com.eventpro.security;

import com.eventpro.entity.users.Organizer;
import com.eventpro.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class DatabaseUserDetailsServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final DatabaseUserDetailsService service = new DatabaseUserDetailsService(this.userRepository);

    @Test
    void looksUpTheEmailIgnoringCase() {
        Organizer organizer = Organizer.builder()
                .id(3L)
                .email("orga@example.com")
                .organisationName("EventPro")
                .build();
        given(this.userRepository.findByEmailIgnoreCase("ORGA@EXAMPLE.COM")).willReturn(Optional.of(organizer));

        UserDetails details = this.service.loadUserByUsername("ORGA@EXAMPLE.COM");

        verify(this.userRepository).findByEmailIgnoreCase("ORGA@EXAMPLE.COM");
        assertEquals("orga@example.com", details.getUsername());
        assertEquals("ROLE_ORGANIZER", details.getAuthorities().iterator().next().getAuthority());
        assertInstanceOf(EventProUserDetails.class, details);
    }

    @Test
    void unknownEmailThrowsUsernameNotFound() {
        given(this.userRepository.findByEmailIgnoreCase("ghost@example.com")).willReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class,
                () -> this.service.loadUserByUsername("ghost@example.com"));
    }
}
