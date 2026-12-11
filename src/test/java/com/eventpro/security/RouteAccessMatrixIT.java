package com.eventpro.security;

import com.eventpro.entity.Event;
import com.eventpro.entity.reservations.Reservation;
import com.eventpro.entity.tickets.EventTicketCategory;
import com.eventpro.entity.users.Administrator;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.ControlAgent;
import com.eventpro.entity.users.Organizer;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RouteAccessMatrixIT extends AbstractSecurityIT {

    @Test
    void rule1OnlyTheExactPublicEventPathsAreOpen() throws Exception {
        Organizer organizer = this.anOrganizer();
        Event event = this.aPublishedEvent(organizer);

        this.mockMvc.perform(get("/api/v1/events")).andExpect(status().isOk());
        this.mockMvc.perform(get("/api/v1/events/{id}", event.getId())).andExpect(status().isOk());

        this.mockMvc.perform(get("/api/v1/events/{id}/promotions", event.getId()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rule2SwaggerDocumentIsPublic() throws Exception {
        this.mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        this.mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    void rule3HealthIsPublicAndTheRestOfActuatorNeedsAdmin() throws Exception {
        this.mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());

        this.mockMvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());

        Administrator admin = this.anAdmin();
        this.mockMvc.perform(get("/actuator/info").with(this.as(admin)))
                .andExpect(result -> {
                    int status = result.getResponse().getStatus();
                    org.junit.jupiter.api.Assertions.assertTrue(status != 401 && status != 403,
                            "admin was refused on /actuator/info: " + status);
                });
    }

    @Test
    void rule4IdentityNeedsAuthentication() throws Exception {
        this.mockMvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
        this.mockMvc.perform(get("/api/v1/auth/me").with(this.as(this.aClient()))).andExpect(status().isOk());
    }

    @Test
    void rule5AdminAreaNeedsAdmin() throws Exception {
        this.mockMvc.perform(get("/api/v1/admin/dashboard").with(this.as(this.aClient())))
                .andExpect(status().isForbidden());
        this.mockMvc.perform(get("/api/v1/admin/dashboard").with(this.as(this.anAdmin())))
                .andExpect(status().isOk());
    }

    @Test
    void rule6TicketCategoriesNeedOrganizerOrAdmin() throws Exception {
        this.mockMvc.perform(get("/api/v1/ticket-categories").with(this.as(this.aClient())))
                .andExpect(status().isForbidden());
        this.mockMvc.perform(get("/api/v1/ticket-categories").with(this.as(this.anOrganizer())))
                .andExpect(status().isOk());
        this.mockMvc.perform(get("/api/v1/ticket-categories").with(this.as(this.anAdmin())))
                .andExpect(status().isOk());
    }

    @Test
    void rule7EventSubResourcesAreNotPublic() throws Exception {
        Organizer organizer = this.anOrganizer();
        Event event = this.aPublishedEvent(organizer);

        this.mockMvc.perform(get("/api/v1/events/{id}/ticket-categories", event.getId()))
                .andExpect(status().isUnauthorized());
        this.mockMvc.perform(get("/api/v1/events/{id}/ticket-categories", event.getId())
                        .with(this.as(this.aClient())))
                .andExpect(status().isForbidden());
        this.mockMvc.perform(get("/api/v1/events/{id}/ticket-categories", event.getId())
                        .with(this.as(organizer)))
                .andExpect(status().isOk());
    }

    @Test
    void rule8OrganizerProfileNeedsOrganizer() throws Exception {
        this.mockMvc.perform(get("/api/v1/organizers/me").with(this.as(this.aClient())))
                .andExpect(status().isForbidden());
        this.mockMvc.perform(get("/api/v1/organizers/me").with(this.as(this.anOrganizer())))
                .andExpect(status().isOk());
    }

    @Test
    void rule9ClientProfileNeedsClient() throws Exception {
        this.mockMvc.perform(get("/api/v1/clients/me").with(this.as(this.anOrganizer())))
                .andExpect(status().isForbidden());
        this.mockMvc.perform(get("/api/v1/clients/me").with(this.as(this.aClient())))
                .andExpect(status().isOk());
    }

    @Test
    void rule10ReservationWritesAreClientOnlyButPaymentReadsAllowAdmin() throws Exception {
        Organizer organizer = this.anOrganizer();
        Event event = this.aPublishedEvent(organizer);
        EventTicketCategory category = this.aCategory(event);
        Client client = this.aClient();
        Reservation reservation = this.aReservation(client, category);
        Administrator admin = this.anAdmin();

        this.mockMvc.perform(post("/api/v1/reservations")
                        .with(this.as(organizer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        this.mockMvc.perform(post("/api/v1/reservations/{reference}/payment", reservation.getReference())
                        .with(this.as(admin)))
                .andExpect(status().isForbidden());

        this.mockMvc.perform(get("/api/v1/reservations/{reference}/payment", reservation.getReference())
                        .with(this.as(admin)))
                .andExpect(status().isNotFound());

        this.mockMvc.perform(post("/api/v1/reservations/{reference}/payment", reservation.getReference())
                        .with(this.as(client)))
                .andExpect(status().isCreated());
    }

    @Test
    void rule11ReservationReadsAndCancelAllowClientAndAdminOnly() throws Exception {
        Reservation reservation = this.aReservation(this.aClient(), this.aCategory(
                this.aPublishedEvent(this.anOrganizer())));
        AdminAndClient only = new AdminAndClient(this.anAdmin(), this.aClient(), this.anOrganizer());

        this.mockMvc.perform(get("/api/v1/reservations/{reference}", reservation.getReference())
                        .with(this.as(only.organizer())))
                .andExpect(status().isForbidden());
        this.mockMvc.perform(get("/api/v1/reservations/{reference}", reservation.getReference())
                        .with(this.as(only.admin())))
                .andExpect(status().isOk());
        this.mockMvc.perform(post("/api/v1/reservations/{reference}/cancel", reservation.getReference())
                        .with(this.as(only.organizer())))
                .andExpect(status().isForbidden());
    }

    @Test
    void rule12CheckInNeedsAgentOrAdmin() throws Exception {
        this.mockMvc.perform(post("/api/v1/check-in/scan")
                        .with(this.as(this.aClient()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\": \"unknown\"}"))
                .andExpect(status().isForbidden());

        ControlAgent agent = this.anAgent();
        this.mockMvc.perform(post("/api/v1/check-in/scan")
                        .with(this.as(agent))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\": \"unknown\"}"))
                .andExpect(status().isNotFound());

        Administrator admin = this.anAdmin();
        this.mockMvc.perform(post("/api/v1/check-in/scan")
                        .with(this.as(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\": \"unknown\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void rule13AnyOtherRequestNeedsAuthentication() throws Exception {
        this.mockMvc.perform(get("/api/v1/unknown")).andExpect(status().isUnauthorized());
        this.mockMvc.perform(get("/api/v1/unknown").with(this.as(this.aClient())))
                .andExpect(status().isNotFound());
    }

    private record AdminAndClient(Administrator admin, Client client, Organizer organizer) {
    }
}
