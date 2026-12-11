package com.eventpro.config;

import com.eventpro.security.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

@ConfigurationProperties(prefix = "app.dev-accounts")
@Validated
public record DevAccountsProperties(boolean enabled, @Valid List<Account> accounts) {

    public DevAccountsProperties {
        accounts = accounts == null ? List.of() : List.copyOf(accounts);
    }

    public record Account(@NotBlank @Email String email, @NotBlank String password, @NotNull Role role) {
    }
}
