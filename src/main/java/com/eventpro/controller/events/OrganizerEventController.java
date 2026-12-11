package com.eventpro.controller.events;

import com.eventpro.controller.ApiPaths;
import com.eventpro.dto.request.events.CreateEventRequest;
import com.eventpro.dto.request.events.UpdateEventRequest;
import com.eventpro.dto.response.PageResponse;
import com.eventpro.dto.response.events.EventResponse;
import com.eventpro.entity.Event;
import com.eventpro.exception.badrequest.ValidationException;
import com.eventpro.mapper.EventMapper;
import com.eventpro.security.CurrentUser;
import com.eventpro.service.EventService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class OrganizerEventController {
    private final EventService service;
    private final EventMapper mapper;

    @PostMapping(ApiPaths.EVENTS)
    public ResponseEntity<EventResponse> create(
            CurrentUser currentUser,
            @Valid @RequestBody
            CreateEventRequest dto
    ) throws ValidationException
    {
        Event event = this.service.create(currentUser.id(), dto);
        return ResponseEntity.status(HttpStatus.CREATED).body(this.mapper.toResponse(event));
    }

    @GetMapping(ApiPaths.ORGANIZER_ME + "/events")
    public PageResponse<EventResponse> list(
            CurrentUser currentUser,
            @PageableDefault(size = 20, sort = "startDate")
            Pageable pageable
    ) {
        return PageResponse.of(this.service.findByOwner(currentUser.id(), pageable).map(this.mapper::toResponse));
    }

    @PatchMapping(ApiPaths.EVENTS + "/{eventId}")
    public EventResponse update(
            CurrentUser currentUser,
            @PathVariable Long eventId,
            @Valid @RequestBody
            UpdateEventRequest dto
    ) throws ValidationException {
        return this.mapper.toResponse(this.service.update(currentUser.id(), eventId, dto));
    }

    @PostMapping(ApiPaths.EVENTS + "/{eventId}/publish")
    public EventResponse publish(
            CurrentUser currentUser,
            @PathVariable Long eventId
    ) {
        return this.mapper.toResponse(this.service.publish(currentUser.id(), eventId));
    }

    @PostMapping(ApiPaths.EVENTS + "/{eventId}/cancel")
    public EventResponse cancel(
            CurrentUser currentUser,
            @PathVariable Long eventId
    ) {
        return this.mapper.toResponse(this.service.cancel(currentUser.id(), eventId));
    }

    @PostMapping(ApiPaths.EVENTS + "/{eventId}/end")
    public EventResponse end(
            CurrentUser currentUser,
            @PathVariable Long eventId
    ) throws ValidationException {
        return this.mapper.toResponse(this.service.end(currentUser.id(), eventId));
    }
}
