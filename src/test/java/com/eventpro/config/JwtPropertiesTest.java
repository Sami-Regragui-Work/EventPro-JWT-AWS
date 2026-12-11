package com.eventpro.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class JwtPropertiesTest {
    private static final String SECRET = "properties-test-secret-at-least-32-byte";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfig.class);

    @Test
    void missingSecretFailsStartup() {
        this.runner.run(context -> assertThat(context).hasFailed());
    }

    @Test
    void blankSecretFailsStartup() {
        this.runner.withPropertyValues("app.jwt.secret=")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void secretUnderThirtyTwoBytesFailsStartup() {
        this.runner.withPropertyValues("app.jwt.secret=too-short")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void validPropertiesBind() {
        this.runner.withPropertyValues(
                        "app.jwt.secret=" + SECRET,
                        "app.jwt.access-expiration-ms=60000",
                        "app.jwt.refresh-expiration-ms=120000")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    JwtProperties properties = context.getBean(JwtProperties.class);
                    assertThat(properties.secret()).isEqualTo(SECRET);
                    assertThat(properties.accessExpirationMs()).isEqualTo(60000L);
                    assertThat(properties.refreshExpirationMs()).isEqualTo(120000L);
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(JwtProperties.class)
    static class TestConfig {
    }
}
