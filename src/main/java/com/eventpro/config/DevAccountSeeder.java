package com.eventpro.config;

import com.eventpro.entity.users.Administrator;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.ControlAgent;
import com.eventpro.entity.users.Organizer;
import com.eventpro.entity.users.User;
import com.eventpro.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Profile({"local", "docker"})
@ConditionalOnProperty(name = "app.dev-accounts.enabled", havingValue = "true")
@RequiredArgsConstructor
public class DevAccountSeeder implements ApplicationRunner {
    private final DevAccountsProperties properties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) {
        this.properties.accounts().forEach(account -> {
            if (this.userRepository.existsByEmailIgnoreCase(account.email())) {
                return;
            }
            this.userRepository.save(this.newUserFor(account));
        });
    }

    private User newUserFor(DevAccountsProperties.Account account) {
        String encodedPassword = this.passwordEncoder.encode(account.password());
        String name = DevAccountSeeder.displayName(account.email());

        return switch (account.role()) {
            case ADMIN -> Administrator.builder()
                    .name(name).email(account.email()).password(encodedPassword)
                    .build();
            case ORGANIZER -> Organizer.builder()
                    .name(name).email(account.email()).password(encodedPassword)
                    .organisationName("EventPro")
                    .build();
            case AGENT_CONTROLE -> ControlAgent.builder()
                    .name(name).email(account.email()).password(encodedPassword)
                    .build();
            case CLIENT -> Client.builder()
                    .name(name).email(account.email()).password(encodedPassword)
                    .build();
        };
    }

    private static String displayName(String email) {
        int at = email.indexOf('@');
        return at > 0 ? email.substring(0, at) : email;
    }
}
