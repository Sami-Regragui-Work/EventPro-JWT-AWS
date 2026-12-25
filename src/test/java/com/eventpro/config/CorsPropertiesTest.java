package com.eventpro.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CorsPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfig.class);

    @Test
    void missingOriginsFailsStartup() {
        this.runner.run(context -> assertThat(context).hasFailed());
    }

    @Test
    void blankOriginFailsStartup() {
        this.runner.withPropertyValues("app.cors.allowed-origins[0]= ")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void commaSeparatedOriginsBind() {
        this.runner.withPropertyValues(
                        "app.cors.allowed-origins=http://localhost:4200,https://app.example.com")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    CorsProperties properties = context.getBean(CorsProperties.class);
                    assertThat(properties.allowedOrigins())
                            .containsExactly("http://localhost:4200", "https://app.example.com");
                });
    }

    @Test
    void corsSourceAllowsConfiguredOriginsOnly() {
        CorsConfigurationSource source = new SecurityConfig().corsConfigurationSource(
                new CorsProperties(List.of("https://app.example.com")));

        CorsConfiguration configuration = source.getCorsConfiguration(
                new MockHttpServletRequest("GET", "/api/v1/events"));

        assertThat(configuration).isNotNull();
        assertThat(configuration.checkOrigin("https://app.example.com"))
                .isEqualTo("https://app.example.com");
        assertThat(configuration.checkOrigin("https://evil.example")).isNull();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(CorsProperties.class)
    static class TestConfig {
    }
}
