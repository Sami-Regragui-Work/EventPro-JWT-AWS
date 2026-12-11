package com.eventpro.security;

import com.eventpro.exception.notfound.ResourceNotFoundException;
import com.eventpro.repository.ReservationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OwnerScope {
    private final ReservationRepository reservationRepository;

    /**
     * Admin: the real owner of the reservation. Others: the caller's own id (services then
     * enforce ownership and answer 404 for foreign references).
     */
    public Long clientIdFor(CurrentUser actor, String reservationReference) {
        if (actor.isAdmin()) {
            return this.reservationRepository.findClientIdByReference(reservationReference)
                    .orElseThrow(() -> new ResourceNotFoundException("Reservation " + reservationReference + " not found"));
        }
        return actor.id();
    }
}
