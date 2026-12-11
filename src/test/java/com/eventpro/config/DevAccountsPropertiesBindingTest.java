package com.eventpro.config;

import com.eventpro.security.Role;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.Validator;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import static org.assertj.core.api.Assertions.assertThat;

class DevAccountsPropertiesBindingTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesConfiguration.class);

    @Test
    void bindsAccountsWithTheirRoles() {
        this.runner
                .withPropertyValues(
                        "app.dev-accounts.enabled=true",
                        "app.dev-accounts.accounts[0].email=admin@eventpro.dev",
                        "app.dev-accounts.accounts[0].password=Admin@123",
                        "app.dev-accounts.accounts[0].role=ADMIN",
                        "app.dev-accounts.accounts[1].email=client@eventpro.dev",
                        "app.dev-accounts.accounts[1].password=Client@123",
                        "app.dev-accounts.accounts[1].role=CLIENT")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(DevAccountsProperties.class);
                    DevAccountsProperties properties = context.getBean(DevAccountsProperties.class);
                    assertThat(properties.enabled()).isTrue();
                    assertThat(properties.accounts()).hasSize(2);
                    assertThat(properties.accounts().get(0).role()).isEqualTo(Role.ADMIN);
                    assertThat(properties.accounts().get(1).role()).isEqualTo(Role.CLIENT);
                });
    }

    @Test
    void blankEmailFailsStartup() {
        this.runner
                .withPropertyValues(
                        "app.dev-accounts.accounts[0].email=",
                        "app.dev-accounts.accounts[0].password=Admin@123",
                        "app.dev-accounts.accounts[0].role=ADMIN")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void invalidRoleFailsStartup() {
        this.runner
                .withPropertyValues(
                        "app.dev-accounts.accounts[0].email=admin@eventpro.dev",
                        "app.dev-accounts.accounts[0].password=Admin@123",
                        "app.dev-accounts.accounts[0].role=NOPE")
                .run(context -> assertThat(context).hasFailed());
    }

    @Configuration
    @EnableConfigurationProperties(DevAccountsProperties.class)
    static class PropertiesConfiguration {
        @Bean
        Validator validator() {
            return new LocalValidatorFactoryBean();
        }
    }
}
