package com.eventpro.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {
        "app.rate-limit.login.limit=1",
        "app.rate-limit.refresh.limit=1",
        "app.rate-limit.register.limit=1"
})
class RateLimitIT extends AbstractSecurityIT {

    @Test
    void theLoginLimitIsPerClientIp() throws Exception {
        this.mockMvc.perform(this.loginFrom("203.0.113.10"))
                .andExpect(status().isUnauthorized());

        this.mockMvc.perform(this.loginFrom("203.0.113.10"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, matchesPattern("\\d+")))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.error").value("Too Many Requests"))
                .andExpect(jsonPath("$.path").value("/api/v1/auth/login"));

        this.mockMvc.perform(this.loginFrom("203.0.113.11"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void theRegisterLimitRejectsTheSecondRequest() throws Exception {
        this.mockMvc.perform(this.registerFrom("203.0.113.20", "limit-a-" + this.uniq() + "@it.eventpro.dev"))
                .andExpect(status().isCreated());

        this.mockMvc.perform(this.registerFrom("203.0.113.20", "limit-b-" + this.uniq() + "@it.eventpro.dev"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, matchesPattern("\\d+")));
    }

    @Test
    void theRefreshLimitRejectsTheSecondRequest() throws Exception {
        this.mockMvc.perform(this.refreshFrom("203.0.113.30"))
                .andExpect(status().isUnauthorized());

        this.mockMvc.perform(this.refreshFrom("203.0.113.30"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
    }

    @Test
    void otherRoutesAreNotLimited() throws Exception {
        this.mockMvc.perform(get("/api/v1/events").with(remoteAddr("203.0.113.40")))
                .andExpect(status().isOk());
        this.mockMvc.perform(get("/api/v1/events").with(remoteAddr("203.0.113.40")))
                .andExpect(status().isOk());
    }

    private MockHttpServletRequestBuilder loginFrom(String ip) {
        return post("/api/v1/auth/login")
                .with(remoteAddr(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email":"ghost@it.eventpro.dev","password":"Wrong@123"}
                        """);
    }

    private MockHttpServletRequestBuilder registerFrom(String ip, String email) {
        return post("/api/v1/auth/register")
                .with(remoteAddr(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Rate Limited","email":"%s","password":"Client@123","role":"CLIENT"}
                        """.formatted(email));
    }

    private MockHttpServletRequestBuilder refreshFrom(String ip) {
        return post("/api/v1/auth/refresh")
                .with(remoteAddr(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"refreshToken":"not-a-real-refresh-token"}
                        """);
    }

    private static RequestPostProcessor remoteAddr(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}
