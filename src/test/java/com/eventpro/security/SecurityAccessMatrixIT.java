package com.eventpro.security;

import com.eventpro.entity.Event;
import com.eventpro.entity.tickets.EventTicketCategory;
import com.eventpro.entity.tickets.Ticket;
import com.eventpro.entity.users.Administrator;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.ControlAgent;
import com.eventpro.entity.users.Organizer;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityAccessMatrixIT extends AbstractSecurityIT {

    @Test
    void t01AnonymousCanViewEvents() throws Exception {
        this.mockMvc.perform(get("/api/v1/events"))
                .andExpect(status().isOk());
    }

    @Test
    void t02IdentityWithoutCredentialsIsRejected() throws Exception {
        this.mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void t03WrongPasswordIsRejected() throws Exception {
        Client client = this.aClient();

        this.mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(client.getEmail(), ANY_PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void t04UnknownUserIsRejected() throws Exception {
        this.mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"ghost-%s@it.eventpro.dev","password":"%s"}
                                """.formatted(this.uniq(), ANY_PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void t05ClientCanReadItsIdentity() throws Exception {
        Client client = this.aClient();

        this.mockMvc.perform(get("/api/v1/auth/me").with(this.as(client)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(client.getId()))
                .andExpect(jsonPath("$.email").value(client.getEmail()))
                .andExpect(jsonPath("$.role").value("CLIENT"));
    }

    @Test
    void t06OrganizerCanCreateAnEvent() throws Exception {
        Organizer organizer = this.anOrganizer();
        Instant now = this.clock.instant();

        this.mockMvc.perform(post("/api/v1/events")
                        .with(this.as(organizer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Created by organizer",
                                  "location": "Main hall",
                                  "startDate": "%s",
                                  "salesOpeningDate": "%s",
                                  "salesClosingDate": "%s",
                                  "capacity": 100
                                }
                                """.formatted(
                                now.plus(30, ChronoUnit.DAYS),
                                now.minus(1, ChronoUnit.HOURS),
                                now.plus(1, ChronoUnit.HOURS))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerId").value(organizer.getId()));
    }

    @Test
    void t07ClientCannotCreateAnEvent() throws Exception {
        Client client = this.aClient();
        Instant now = this.clock.instant();

        this.mockMvc.perform(post("/api/v1/events")
                        .with(this.as(client))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Should not be created",
                                  "location": "Main hall",
                                  "startDate": "%s",
                                  "salesOpeningDate": "%s",
                                  "salesClosingDate": "%s",
                                  "capacity": 100
                                }
                                """.formatted(
                                now.plus(30, ChronoUnit.DAYS),
                                now.minus(1, ChronoUnit.HOURS),
                                now.plus(1, ChronoUnit.HOURS))))
                .andExpect(status().isForbidden());
    }

    @Test
    void t08ClientCanCreateAReservation() throws Exception {
        Organizer organizer = this.anOrganizer();
        Event event = this.aPublishedEvent(organizer);
        EventTicketCategory category = this.aCategory(event);
        Client client = this.aClient();

        this.mockMvc.perform(post("/api/v1/reservations")
                        .with(this.as(client))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventId": %d,
                                  "reservationLines": [{"eventTicketCategoryId": %d, "quantity": 1}]
                                }
                                """.formatted(event.getId(), category.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reference").isNotEmpty());
    }

    @Test
    void t09OrganizerCannotCreateAReservation() throws Exception {
        Organizer organizer = this.anOrganizer();
        Event event = this.aPublishedEvent(organizer);
        EventTicketCategory category = this.aCategory(event);

        this.mockMvc.perform(post("/api/v1/reservations")
                        .with(this.as(organizer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventId": %d,
                                  "reservationLines": [{"eventTicketCategoryId": %d, "quantity": 1}]
                                }
                                """.formatted(event.getId(), category.getId())))
                .andExpect(status().isForbidden());
    }

    @Test
    void t10AgentCanScanATicket() throws Exception {
        ControlAgent agent = this.anAgent();
        Organizer organizer = this.anOrganizer();
        Event event = this.aPublishedEvent(organizer);
        EventTicketCategory category = this.aCategory(event);
        Client client = this.aClient();
        Ticket ticket = this.aValidTicket(this.theOnlyLine(this.aReservation(client, category)));

        this.mockMvc.perform(post("/api/v1/check-in/scan")
                        .with(this.as(agent))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\": \"%s\"}".formatted(ticket.getCode())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ticket.getCode()))
                .andExpect(jsonPath("$.status").value("USED"));
    }

    @Test
    void t11ClientCannotCheckIn() throws Exception {
        Client client = this.aClient();

        this.mockMvc.perform(post("/api/v1/check-in/scan")
                        .with(this.as(client))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\": \"anything\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void t12AdminCanReadTheDashboard() throws Exception {
        Administrator admin = this.anAdmin();

        this.mockMvc.perform(get("/api/v1/admin/dashboard").with(this.as(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.users").isNumber());
    }

    @Test
    void t13OrganizerCannotReadTheAdminDashboard() throws Exception {
        Organizer organizer = this.anOrganizer();

        this.mockMvc.perform(get("/api/v1/admin/dashboard").with(this.as(organizer)))
                .andExpect(status().isForbidden());
    }
}
