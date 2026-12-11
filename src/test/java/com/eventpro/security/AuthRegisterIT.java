package com.eventpro.security;

import com.eventpro.entity.users.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthRegisterIT extends AbstractSecurityIT {

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void aClientRegistersWithAHashAndNoPasswordInTheResponse() throws Exception {
        String email = "new-client-" + this.uniq() + "@it.eventpro.dev";

        this.mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"New Client","email":"%s",
                                 "password":"Client@123","role":"CLIENT","phone":"+212600000000"}
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.role").value("CLIENT"))
                .andExpect(jsonPath("$.password").doesNotExist());

        User stored = this.userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertNotEquals("Client@123", stored.getPassword());
        assertTrue(this.passwordEncoder.matches("Client@123", stored.getPassword()));
    }

    @Test
    void anOrganizerWithoutAnOrganisationNameReturns400() throws Exception {
        this.mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"New Organizer","email":"orga-%s@it.eventpro.dev",
                                 "password":"Orga@123","role":"ORGANIZER"}
                                """.formatted(this.uniq())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.organisationName").isNotEmpty());
    }

    @Test
    void theSameEmailInAnotherCaseReturns409() throws Exception {
        String email = "case-" + this.uniq() + "@it.eventpro.dev";
        String body = """
                {"name":"Amina","email":"%s","password":"Client@123","role":"CLIENT"}
                """;

        this.mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted(email)))
                .andExpect(status().isCreated());

        this.mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted(email.toUpperCase())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void anAdminRoleIsRejectedWithTheStandardBody() throws Exception {
        this.mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Amina","email":"admin-%s@it.eventpro.dev",
                                 "password":"Client@123","role":"ADMIN"}
                                """.formatted(this.uniq())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
    }

    @Test
    void theStoredEmailIsNormalizedToLowerCase() throws Exception {
        String local = "Mixed-" + this.uniq();

        this.mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Amina","email":"%s@it.eventpro.dev",
                                 "password":"Client@123","role":"CLIENT"}
                                """.formatted(local)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value((local + "@it.eventpro.dev").toLowerCase()));

        User stored = this.userRepository.findByEmailIgnoreCase(local.toLowerCase() + "@it.eventpro.dev")
                .orElseThrow();
        assertEquals((local + "@it.eventpro.dev").toLowerCase(), stored.getEmail());
    }
}
