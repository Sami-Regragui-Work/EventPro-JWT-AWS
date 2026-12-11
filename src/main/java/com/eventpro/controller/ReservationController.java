package com.eventpro.controller;

import com.eventpro.dto.request.reservations.CreateReservationRequest;
import com.eventpro.dto.response.reservations.ReservationResponse;
import com.eventpro.entity.reservations.Reservation;
import com.eventpro.exception.badrequest.ValidationException;
import com.eventpro.mapper.ReservationMapper;
import com.eventpro.security.CurrentUser;
import com.eventpro.security.OwnerScope;
import com.eventpro.service.ReservationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(ApiPaths.RESERVATIONS)
@RequiredArgsConstructor
public class ReservationController {
    private final ReservationService service;
    private final ReservationMapper mapper;
    private final OwnerScope ownerScope;

    @PostMapping
    public ResponseEntity<ReservationResponse> create(
        CurrentUser currentUser,
        @Valid @RequestBody
        CreateReservationRequest dto
    ) throws ValidationException
    {
        return ResponseEntity.status(HttpStatus.CREATED).body(this.mapper.toResponse(this.service.create(currentUser.id(), dto)));
    }

    @GetMapping("/{reference}")
    public ResponseEntity<ReservationResponse> getByReference(
        CurrentUser currentUser,
        @PathVariable String reference
    ) {
        Reservation reservation = this.service.getByReference(this.ownerScope.clientIdFor(currentUser, reference), reference);
        return ResponseEntity.ok(this.mapper.toResponse(reservation));
    }

    @PostMapping("/{reference}/cancel")
    public ResponseEntity<ReservationResponse> cancel(
        CurrentUser currentUser,
        @PathVariable String reference
    ) {
        Reservation canceledReservation = this.service.cancelByClient(this.ownerScope.clientIdFor(currentUser, reference), reference);
        return ResponseEntity.ok(this.mapper.toResponse(canceledReservation));
    }
}
