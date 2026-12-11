package com.eventpro.security;

import com.eventpro.entity.Event;
import com.eventpro.entity.reservations.Reservation;
import com.eventpro.entity.tickets.EventTicketCategory;
import com.eventpro.entity.users.Administrator;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.Organizer;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OwnershipBolaIT extends AbstractSecurityIT {

    @Test
    void anotherOrganizerCannotTouchTheFirstOrganizersEvent() throws Exception {
        Organizer owner = this.anOrganizer();
        Organizer intruder = this.anOrganizer();
        Event event = this.aPublishedEvent(owner);
        this.aCategory(event);

        this.mockMvc.perform(get("/api/v1/events/{id}/ticket-categories", event.getId())
                        .with(this.as(intruder)))
                .andExpect(status().isNotFound());

        this.mockMvc.perform(get("/api/v1/events/{id}/promotions", event.getId())
                        .with(this.as(intruder)))
                .andExpect(status().isNotFound());

        this.mockMvc.perform(patch("/api/v1/events/{id}", event.getId())
                        .with(this.as(intruder))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());

        this.mockMvc.perform(post("/api/v1/events/{id}/publish", event.getId())
                        .with(this.as(intruder)))
                .andExpect(status().isNotFound());

        this.mockMvc.perform(post("/api/v1/events/{id}/cancel", event.getId())
                        .with(this.as(intruder)))
                .andExpect(status().isNotFound());
    }

    @Test
    void theOwnerStillSeesItsOwnEvent() throws Exception {
        Organizer owner = this.anOrganizer();
        Event event = this.aPublishedEvent(owner);
        this.aCategory(event);

        this.mockMvc.perform(get("/api/v1/events/{id}/ticket-categories", event.getId())
                        .with(this.as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void anotherClientCannotReadPayOrCancelAForeignReservation() throws Exception {
        Organizer organizer = this.anOrganizer();
        Event event = this.aPublishedEvent(organizer);
        EventTicketCategory category = this.aCategory(event);
        Client owner = this.aClient();
        Client intruder = this.aClient();
        Reservation reservation = this.aReservation(owner, category);

        this.mockMvc.perform(get("/api/v1/reservations/{reference}", reservation.getReference())
                        .with(this.as(intruder)))
                .andExpect(status().isNotFound());

        this.mockMvc.perform(get("/api/v1/reservations/{reference}/payment", reservation.getReference())
                        .with(this.as(intruder)))
                .andExpect(status().isNotFound());

        this.mockMvc.perform(post("/api/v1/reservations/{reference}/payment", reservation.getReference())
                        .with(this.as(intruder)))
                .andExpect(status().isNotFound());

        this.mockMvc.perform(post("/api/v1/reservations/{reference}/cancel", reservation.getReference())
                        .with(this.as(intruder)))
                .andExpect(status().isNotFound());
    }

    @Test
    void theOwningClientCanReadItsReservation() throws Exception {
        Organizer organizer = this.anOrganizer();
        Event event = this.aPublishedEvent(organizer);
        EventTicketCategory category = this.aCategory(event);
        Client owner = this.aClient();
        Reservation reservation = this.aReservation(owner, category);

        this.mockMvc.perform(get("/api/v1/reservations/{reference}", reservation.getReference())
                        .with(this.as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value(reservation.getReference()));
    }

    @Test
    void theAdminCanReadAReservationAndItsPayment() throws Exception {
        Organizer organizer = this.anOrganizer();
        Event event = this.aPublishedEvent(organizer);
        EventTicketCategory category = this.aCategory(event);
        Client owner = this.aClient();
        Reservation reservation = this.aReservation(owner, category);
        this.aSuccessfulPayment(reservation);
        Administrator admin = this.anAdmin();

        this.mockMvc.perform(get("/api/v1/reservations/{reference}", reservation.getReference())
                        .with(this.as(admin)))
                .andExpect(status().isOk());

        this.mockMvc.perform(get("/api/v1/reservations/{reference}/payment", reservation.getReference())
                        .with(this.as(admin)))
                .andExpect(status().isOk());
    }

    @Test
    void theAdminCannotInitiateAPaymentBecauseTheMatrixReservesItForClients() throws Exception {
        Organizer organizer = this.anOrganizer();
        Event event = this.aPublishedEvent(organizer);
        EventTicketCategory category = this.aCategory(event);
        Client owner = this.aClient();
        Reservation reservation = this.aReservation(owner, category);
        Administrator admin = this.anAdmin();

        this.mockMvc.perform(post("/api/v1/reservations/{reference}/payment", reservation.getReference())
                        .with(this.as(admin)))
                .andExpect(status().isForbidden());
    }
}
