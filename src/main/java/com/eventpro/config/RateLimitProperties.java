package com.eventpro.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(Policy login, Policy refresh, Policy register) {

    public RateLimitProperties {
        login = login == null ? new Policy(5, Duration.ofMinutes(1)) : login;
        refresh = refresh == null ? new Policy(10, Duration.ofMinutes(1)) : refresh;
        register = register == null ? new Policy(5, Duration.ofHours(1)) : register;
    }

    public record Policy(int limit, Duration window) {
        public Policy {
            if (limit < 1) {
                throw new IllegalArgumentException("Rate limit must be at least 1");
            }
            if (window == null || window.isZero() || window.isNegative()) {
                throw new IllegalArgumentException("Rate limit window must be positive");
            }
        }
    }
}
