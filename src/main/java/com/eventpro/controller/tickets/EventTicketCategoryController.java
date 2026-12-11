package com.eventpro.controller.tickets;

import com.eventpro.controller.ApiPaths;
import com.eventpro.dto.request.tickets.AttachTicketCategoryRequest;
import com.eventpro.dto.request.tickets.UpdateTicketCategoryRequest;
import com.eventpro.dto.response.tickets.EventTicketCategoryResponse;
import com.eventpro.exception.badrequest.ValidationException;
import com.eventpro.mapper.EventTicketCategoryMapper;
import com.eventpro.security.CurrentUser;
import com.eventpro.service.EventTicketCategoryService;
import com.eventpro.service.EventTicketCategoryService.CategoryStock;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class EventTicketCategoryController {
    private final EventTicketCategoryService service;
    private final EventTicketCategoryMapper mapper;

    @GetMapping(ApiPaths.EVENTS + "/{eventId}/ticket-categories")
    public List<EventTicketCategoryResponse> list(
            CurrentUser currentUser,
            @PathVariable Long eventId
    ) {
        return this.service.list(currentUser.id(), eventId).stream()
                .map(stock -> this.mapper.toStockResponse(stock.category(), stock.reservedQuantity(), stock.soldQuantity(), stock.availableQuantity()))
                .toList();
    }

    @PostMapping(ApiPaths.EVENTS + "/{eventId}/ticket-categories")
    public ResponseEntity<EventTicketCategoryResponse> attach(
            CurrentUser currentUser,
            @PathVariable Long eventId,
            @Valid @RequestBody
            AttachTicketCategoryRequest dto
    ) throws ValidationException
    {
        EventTicketCategoryService.CategoryStock stock = this.service.attach(currentUser.id(), eventId, dto);
        return ResponseEntity.status(HttpStatus.CREATED).body(
                this.mapper.toStockResponse(stock.category(), stock.reservedQuantity(), stock.soldQuantity(), stock.availableQuantity()));
    }

    @PatchMapping(ApiPaths.EVENTS + "/{eventId}/ticket-categories/{id}")
    public EventTicketCategoryResponse update(
            CurrentUser currentUser,
            @PathVariable Long eventId,
            @PathVariable Long id,
            @Valid @RequestBody
            UpdateTicketCategoryRequest dto
    ) throws ValidationException
    {
        CategoryStock stock = this.service.update(currentUser.id(), eventId, id, dto);
        return this.mapper.toStockResponse(stock.category(), stock.reservedQuantity(), stock.soldQuantity(), stock.availableQuantity());
    }

    @DeleteMapping(ApiPaths.EVENTS + "/{eventId}/ticket-categories/{id}")
    public ResponseEntity<Void> remove(
            CurrentUser currentUser,
            @PathVariable Long eventId,
            @PathVariable Long id
    )
    {
        this.service.remove(currentUser.id(), eventId, id);
        return ResponseEntity.noContent().build();
    }
}
