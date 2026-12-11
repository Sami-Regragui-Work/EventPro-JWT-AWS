package com.eventpro;

import com.eventpro.dto.request.reservations.CreateReservationRequest;

public final class ReservationRequests {

    private ReservationRequests() {
    }

    public static CreateReservationRequest forEvent(CreateReservationRequest request, Long eventId) {
        request.setEventId(eventId);
        return request;
    }
}
