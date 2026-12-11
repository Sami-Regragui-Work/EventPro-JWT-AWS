package com.eventpro.security;

import com.eventpro.entity.Event;
import com.eventpro.entity.users.Administrator;
import com.eventpro.entity.users.Organizer;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EventOwnershipIT extends AbstractSecurityIT {

    @Test
    void anAdminCreatesAnEventOwnedByTheAdmin() throws Exception {
        Administrator admin = this.anAdmin();

        this.mockMvc.perform(post("/api/v1/events")
                        .with(this.as(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(this.createBody()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerId").value(admin.getId()))
                .andExpect(jsonPath("$.ownerName").value(admin.getName()))
                .andExpect(jsonPath("$.organizerId").doesNotExist());
    }

    @Test
    void anOrganizerCannotMutateAnAdminsEvent() throws Exception {
        Administrator admin = this.anAdmin();
        Organizer organizer = this.anOrganizer();
        Event event = this.aPublishedEvent(admin);

        this.mockMvc.perform(patch("/api/v1/events/{id}", event.getId())
                        .with(this.as(organizer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());

        this.mockMvc.perform(post("/api/v1/events/{id}/publish", event.getId())
                        .with(this.as(organizer)))
                .andExpect(status().isNotFound());
    }

    @Test
    void anAdminCannotMutateAnOrganizersEvent() throws Exception {
        Organizer organizer = this.anOrganizer();
        Administrator admin = this.anAdmin();
        Event event = this.aPublishedEvent(organizer);

        this.mockMvc.perform(patch("/api/v1/events/{id}", event.getId())
                        .with(this.as(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());

        this.mockMvc.perform(post("/api/v1/events/{id}/cancel", event.getId())
                        .with(this.as(admin)))
                .andExpect(status().isNotFound());
    }

    private String createBody() {
        Instant now = this.clock.instant();
        return """
                {"title":"Admin event","location":"Casablanca",
                 "startDate":"%s","salesOpeningDate":"%s","salesClosingDate":"%s","capacity":50}
                """.formatted(
                now.plus(30, ChronoUnit.DAYS),
                now.minus(1, ChronoUnit.HOURS),
                now.plus(1, ChronoUnit.HOURS));
    }
}
