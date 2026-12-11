package com.eventpro.security;

import com.eventpro.entity.users.Client;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class JwtAuthenticationFilterIT extends AbstractSecurityIT {

    @Autowired
    private JwtService jwtService;

    @Test
    void validBearerTokenAuthenticatesTheRequest() throws Exception {
        Client client = this.aClient();
        String token = this.jwtService.generateAccessToken(new EventProUserDetails(client));

        this.mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(client.getEmail()));
    }

    @Test
    void invalidBearerTokenIsChallenged() throws Exception {
        this.mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"EventPro\""))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tokenOfADeletedUserDoesNotAuthenticate() throws Exception {
        Client client = this.aClient();
        String token = this.jwtService.generateAccessToken(new EventProUserDetails(client));
        this.userRepository.deleteById(client.getId());

        this.mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void basicAuthenticationStillWorks() throws Exception {
        this.mockMvc.perform(get("/api/v1/auth/me").with(this.as(this.aClient())))
                .andExpect(status().isOk());
    }
}
