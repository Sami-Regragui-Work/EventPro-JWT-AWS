package com.eventpro.config;

import com.eventpro.TestPasswords;
import com.eventpro.entity.users.Administrator;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.ControlAgent;
import com.eventpro.entity.users.Organizer;
import com.eventpro.entity.users.User;
import com.eventpro.repository.UserRepository;
import com.eventpro.security.Role;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class DevAccountSeederTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final DevAccountsProperties properties = new DevAccountsProperties(true, List.of(
            new DevAccountsProperties.Account("admin@eventpro.dev", TestPasswords.PLAIN, Role.ADMIN),
            new DevAccountsProperties.Account("orga@eventpro.dev", TestPasswords.PLAIN, Role.ORGANIZER),
            new DevAccountsProperties.Account("agent@eventpro.dev", TestPasswords.PLAIN, Role.AGENT_CONTROLE),
            new DevAccountsProperties.Account("client@eventpro.dev", TestPasswords.PLAIN, Role.CLIENT)));
    private final DevAccountSeeder seeder = new DevAccountSeeder(this.properties, this.userRepository, this.passwordEncoder);

    @Test
    void createsTheRightSubclassPerRoleWithAHashedPassword() {
        given(this.userRepository.existsByEmailIgnoreCase(anyString())).willReturn(false);

        this.seeder.run(null);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(this.userRepository, times(4)).save(saved.capture());
        List<User> users = saved.getAllValues();

        assertInstanceOf(Administrator.class, users.get(0));
        assertInstanceOf(Organizer.class, users.get(1));
        assertInstanceOf(ControlAgent.class, users.get(2));
        assertInstanceOf(Client.class, users.get(3));
        users.forEach(user -> {
            assertNotEquals(TestPasswords.PLAIN, user.getPassword());
            assertTrue(this.passwordEncoder.matches(TestPasswords.PLAIN, user.getPassword()));
        });
    }

    @Test
    void isIdempotentWhenTheAccountAlreadyExists() {
        given(this.userRepository.existsByEmailIgnoreCase(anyString())).willReturn(true);

        this.seeder.run(null);

        verify(this.userRepository, times(0)).save(org.mockito.ArgumentMatchers.any(User.class));
    }
}
