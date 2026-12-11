package com.eventpro.dto.response.dashboards;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class AdminOverviewResponse {
    private final long users;
    private final long events;
    private final long publishedEvents;
    private final long reservations;
    private final long confirmedReservations;
    private final long ticketsIssued;
}
