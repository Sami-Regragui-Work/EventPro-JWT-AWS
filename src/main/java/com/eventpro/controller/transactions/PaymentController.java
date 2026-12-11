package com.eventpro.controller.transactions;

import com.eventpro.controller.ApiPaths;
import com.eventpro.dto.request.payments.ConfirmPaymentRequest;
import com.eventpro.dto.response.payments.PaymentResponse;
import com.eventpro.entity.transactions.Payment;
import com.eventpro.exception.notfound.ResourceNotFoundException;
import com.eventpro.mapper.PaymentMapper;
import com.eventpro.security.CurrentUser;
import com.eventpro.security.OwnerScope;
import com.eventpro.service.PaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(ApiPaths.RESERVATIONS + "/{reference}/payment")
@RequiredArgsConstructor
public class PaymentController {
    private final PaymentService service;
    private final PaymentMapper mapper;
    private final OwnerScope ownerScope;

    @PostMapping
    public ResponseEntity<PaymentResponse> initiate(
            CurrentUser currentUser,
            @PathVariable String reference
    ) {
        Long clientId = this.ownerScope.clientIdFor(currentUser, reference);
        HttpStatus status;
        try {
            this.service.getPayment(clientId, reference);
            status = HttpStatus.OK;
        } catch (ResourceNotFoundException absent) {
            status = HttpStatus.CREATED;
        }

        Payment payment = this.service.initiate(clientId, reference);
        return ResponseEntity.status(status).body(this.mapper.toResponse(payment));
    }

    @PostMapping("/confirm")
    public ResponseEntity<PaymentResponse> confirm(
            CurrentUser currentUser,
            @PathVariable String reference,
            @Valid @RequestBody ConfirmPaymentRequest dto
    ) {
        Payment payment = this.service.confirm(this.ownerScope.clientIdFor(currentUser, reference), reference, dto.getIdempotencyKey());
        return ResponseEntity.ok(this.mapper.toResponse(payment));
    }

    @GetMapping
    public ResponseEntity<PaymentResponse> get(
            CurrentUser currentUser,
            @PathVariable String reference
    ) {
        return ResponseEntity.ok(this.mapper.toResponse(this.service.getPayment(this.ownerScope.clientIdFor(currentUser, reference), reference)));
    }
}
