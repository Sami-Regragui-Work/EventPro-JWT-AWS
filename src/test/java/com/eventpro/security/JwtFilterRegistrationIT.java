package com.eventpro.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.security.web.SecurityFilterChain;

import static org.assertj.core.api.Assertions.assertThat;

class JwtFilterRegistrationIT extends AbstractSecurityIT {

    @Autowired
    private FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterRegistration;

    @Autowired
    private SecurityFilterChain securityFilterChain;

    @Test
    void theFilterRunsInTheSecurityChainOnly() {
        assertThat(this.securityFilterChain.getFilters())
                .filteredOn(JwtAuthenticationFilter.class::isInstance)
                .hasSize(1);
        assertThat(this.jwtFilterRegistration.isEnabled()).isFalse();
    }
}
