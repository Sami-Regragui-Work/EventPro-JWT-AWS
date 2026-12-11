package com.eventpro.controller.transactions;

import com.eventpro.controller.ApiPaths;
import com.eventpro.dto.request.CreatePromotionRequest;
import com.eventpro.dto.response.PromotionResponse;
import com.eventpro.exception.badrequest.ValidationException;
import com.eventpro.mapper.PromotionMapper;
import com.eventpro.security.CurrentUser;
import com.eventpro.service.PromotionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class PromotionController {
    private final PromotionService service;
    private final PromotionMapper mapper;

    @GetMapping(ApiPaths.EVENTS + "/{eventId}/promotions")
    public List<PromotionResponse> list(
            CurrentUser currentUser,
            @PathVariable Long eventId
    )
    {
        return this.service.list(currentUser.id(), eventId).stream().map(this.mapper::toResponse).toList();
    }

    @PostMapping(ApiPaths.EVENTS + "/{eventId}/promotions")
    public ResponseEntity<PromotionResponse> create(
            CurrentUser currentUser,
            @PathVariable Long eventId,
            @Valid @RequestBody CreatePromotionRequest dto
    ) throws ValidationException
    {
        return ResponseEntity.status(HttpStatus.CREATED).body(this.mapper.toResponse(this.service.create(currentUser.id(), eventId, dto)));
    }

    @DeleteMapping(ApiPaths.EVENTS + "/{eventId}/promotions/{id}")
    public ResponseEntity<Void> delete(
            CurrentUser currentUser,
            @PathVariable Long eventId,
            @PathVariable Long id
    )
    {
        this.service.delete(currentUser.id(), eventId, id);
        return ResponseEntity.noContent().build();
    }
}
