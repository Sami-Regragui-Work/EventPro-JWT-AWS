package com.eventpro.security;

import com.eventpro.entity.users.Client;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BasicAuthChallengeIT extends AbstractSecurityIT {

    @Test
    void anonymousRequestCarriesABasicChallenge() throws Exception {
        this.mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"EventPro\""))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/v1/auth/me"))
                .andExpect(jsonPath("$.timestamp")
                        .value(org.hamcrest.Matchers.matchesPattern(
                                "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z")));
    }

    @Test
    void wrongPasswordAndUnknownUserAreIndistinguishable() throws Exception {
        Client client = this.aClient();

        MvcResult wrongPassword = this.mockMvc.perform(get("/api/v1/auth/me")
                        .with(httpBasic(client.getEmail(), ANY_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andReturn();

        MvcResult unknownUser = this.mockMvc.perform(get("/api/v1/auth/me")
                        .with(httpBasic("ghost-" + this.uniq() + "@it.eventpro.dev", ANY_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertEquals(
                normalize(wrongPassword.getResponse().getContentAsString()),
                normalize(unknownUser.getResponse().getContentAsString()));
    }

    private static String normalize(String body) {
        return body.replaceAll("\"timestamp\":\"[^\"]*\"", "\"timestamp\":\"IGNORED\"");
    }
}
