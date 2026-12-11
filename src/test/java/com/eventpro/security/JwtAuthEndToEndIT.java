package com.eventpro.security;

import com.eventpro.TestPasswords;
import com.eventpro.entity.users.Client;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class JwtAuthEndToEndIT extends AbstractSecurityIT {
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String REFRESH = "/api/v1/auth/refresh";
    private static final String LOGOUT = "/api/v1/auth/logout";

    @Test
    void loginReturnsATokenPairAndTheAccessTokenAuthenticates() throws Exception {
        Client client = this.aClient();

        Tokens tokens = this.login(client);

        assertTrue(tokens.accessToken().contains("."));
        this.mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(client.getEmail()))
                .andExpect(jsonPath("$.role").value("CLIENT"));
    }

    @Test
    void loginErrorIsTheSameForAWrongPasswordAndAnUnknownEmail() throws Exception {
        Client client = this.aClient();

        MvcResult wrongPassword = this.mockMvc.perform(this.loginRequest(client.getEmail(), ANY_PASSWORD))
                .andExpect(status().isUnauthorized())
                .andReturn();
        MvcResult unknownEmail = this.mockMvc.perform(
                        this.loginRequest("ghost-" + this.uniq() + "@it.eventpro.dev", ANY_PASSWORD))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertEquals(
                normalize(wrongPassword.getResponse().getContentAsString()),
                normalize(unknownEmail.getResponse().getContentAsString()));
    }

    @Test
    void refreshRotatesTheTokenAndRejectsTheOldOne() throws Exception {
        Client client = this.aClient();
        Tokens first = this.login(client);

        Tokens second = this.refresh(first.refreshToken());

        assertNotEquals(first.refreshToken(), second.refreshToken());
        assertTrue(second.accessToken().contains("."));

        this.mockMvc.perform(this.refreshRequest(first.refreshToken()))
                .andExpect(status().isUnauthorized());
        this.mockMvc.perform(this.refreshRequest(second.refreshToken()))
                .andExpect(status().isOk());
    }

    @Test
    void logoutRevokesTheRefreshTokenAndIsIdempotent() throws Exception {
        Client client = this.aClient();
        Tokens tokens = this.login(client);

        this.mockMvc.perform(this.logoutRequest(tokens.refreshToken()))
                .andExpect(status().isNoContent());
        this.mockMvc.perform(this.refreshRequest(tokens.refreshToken()))
                .andExpect(status().isUnauthorized());
        this.mockMvc.perform(this.logoutRequest(tokens.refreshToken()))
                .andExpect(status().isNoContent());
    }

    private Tokens login(Client client) throws Exception {
        MvcResult result = this.mockMvc.perform(this.loginRequest(client.getEmail(), TestPasswords.PLAIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn();
        return tokensFrom(result);
    }

    private Tokens refresh(String refreshToken) throws Exception {
        MvcResult result = this.mockMvc.perform(this.refreshRequest(refreshToken))
                .andExpect(status().isOk())
                .andReturn();
        return tokensFrom(result);
    }

    private static Tokens tokensFrom(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        return new Tokens(JsonPath.read(body, "$.accessToken"), JsonPath.read(body, "$.refreshToken"));
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder loginRequest(
            String email, String password) {
        return post(LOGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder refreshRequest(
            String refreshToken) {
        return post(REFRESH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refreshToken + "\"}");
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder logoutRequest(
            String refreshToken) {
        return post(LOGOUT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refreshToken + "\"}");
    }

    private static String normalize(String body) {
        return body.replaceAll("\"timestamp\":\"[^\"]*\"", "\"timestamp\":\"IGNORED\"");
    }

    private record Tokens(String accessToken, String refreshToken) {
    }
}
