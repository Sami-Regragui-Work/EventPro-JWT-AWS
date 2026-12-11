package com.eventpro.security;

import com.eventpro.entity.users.Administrator;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.Organizer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class PasswordNotExposedIT extends AbstractSecurityIT {

    @Test
    void noResponseContainsAPasswordOrHash() throws Exception {
        Client client = this.aClient();
        Organizer organizer = this.anOrganizer();
        Administrator admin = this.anAdmin();

        this.assertClean(this.mockMvc.perform(get("/api/v1/auth/me").with(this.as(client)))
                .andReturn().getResponse().getContentAsString(), client);
        this.assertClean(this.mockMvc.perform(get("/api/v1/clients/me").with(this.as(client)))
                .andReturn().getResponse().getContentAsString(), client);
        this.assertClean(this.mockMvc.perform(get("/api/v1/organizers/me").with(this.as(organizer)))
                .andReturn().getResponse().getContentAsString(), organizer);
        this.assertClean(this.mockMvc.perform(get("/api/v1/admin/users").with(this.as(admin)))
                .andReturn().getResponse().getContentAsString(), client, organizer);
        this.assertClean(this.mockMvc.perform(get("/api/v1/admin/clients/" + client.getId()).with(this.as(admin)))
                .andReturn().getResponse().getContentAsString(), client);
        this.assertClean(this.mockMvc.perform(get("/api/v1/admin/organizers/" + organizer.getId()).with(this.as(admin)))
                .andReturn().getResponse().getContentAsString(), organizer);
    }

    private void assertClean(String body, com.eventpro.entity.users.User... users) {
        assertFalse(body.matches("(?s).*\"password\"\s*:.*"), "response leaked a password field: " + body);
        for (var user : users) {
            assertFalse(body.contains(user.getPassword()), "response leaked a password hash: " + body);
        }
    }
}
