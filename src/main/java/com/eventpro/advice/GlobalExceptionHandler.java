package com.eventpro.advice;

import com.eventpro.dto.response.ErrorResponse;
import com.eventpro.exception.conflict.*;
import com.eventpro.exception.internalservererror.InternalServerErrorException;
import com.eventpro.exception.notfound.NotFoundException;
import com.eventpro.exception.badrequest.ValidationException;
import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final Clock clock;

    public GlobalExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    // 400 for validation violation
    @Override
    protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, @NonNull HttpHeaders headers, @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        HttpStatus statusBadReq = HttpStatus.BAD_REQUEST;
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(fieldError -> fieldErrors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage()));

        String message = ex instanceof ValidationException ve ? ve.getMessage() : "Validation failed";

        return ResponseEntity.status(status).body(
                ErrorResponse.builder()
                        .timestamp(this.clock.instant())
                        .status(statusBadReq.value())
                        .error(statusBadReq.getReasonPhrase())
                        .message(message)
                        .path(GlobalExceptionHandler.getWebRequestPath(request))
                        .fieldErrors(fieldErrors)
                        .build()
        );
    }

    // 400 for a body Jackson cannot deserialize (malformed JSON, unknown enum value, ...)
    @Override
    protected @Nullable ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex, @NonNull HttpHeaders headers, @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        HttpStatus statusBadReq = HttpStatus.BAD_REQUEST;
        return ResponseEntity.status(statusBadReq).body(
                ErrorResponse.builder()
                        .timestamp(this.clock.instant())
                        .status(statusBadReq.value())
                        .error(statusBadReq.getReasonPhrase())
                        .message("Malformed request body")
                        .path(GlobalExceptionHandler.getWebRequestPath(request))
                        .build()
        );
    }

    @ExceptionHandler(NotFoundException.class) // 404
    public ResponseEntity<ErrorResponse> handleNotFound(NotFoundException e, HttpServletRequest req) {
        return this.buildResponseEntity(HttpStatus.NOT_FOUND, e.getMessage(), req);
    }

    @ExceptionHandler(ConflictException.class) // 409
    public ResponseEntity<ErrorResponse> handleConflict(ConflictException e, HttpServletRequest req) {
        return this.buildResponseEntity(HttpStatus.CONFLICT, e.getMessage(), req);
    }

    @ExceptionHandler(AccessDeniedException.class) // 403
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException e, HttpServletRequest req) {
        return this.buildResponseEntity(HttpStatus.FORBIDDEN, "You do not have permission to perform this action", req);
    }

    @ExceptionHandler(AuthenticationException.class) // 401
    public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException e, HttpServletRequest req) {
        return this.buildResponseEntity(HttpStatus.UNAUTHORIZED, "Authentication is required or the credentials are invalid", req);
    }

    @ExceptionHandler(InternalServerErrorException.class) // 500
    public ResponseEntity<ErrorResponse> handleSystem(InternalServerErrorException e, HttpServletRequest req) {
        log.error("System failure on {}", req.getRequestURI(), e);
        return this.buildResponseEntity(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error", req);
    }

    @ExceptionHandler(Exception.class) // 500, anything not matched above or by Spring
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception e, HttpServletRequest req) {
        log.error("Unhandled exception on {}", req.getRequestURI(), e);
        return this.buildResponseEntity(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error", req);
    }

    private ResponseEntity<ErrorResponse> buildResponseEntity(HttpStatus status, String message, HttpServletRequest req) {
        return ResponseEntity.status(status).body(this.buildErrorResponse(status, message, req));
    }

    private ErrorResponse buildErrorResponse(HttpStatus status, String message, HttpServletRequest req) {
        return ErrorResponse.builder().timestamp(this.clock.instant()).status(status.value()).error(status.getReasonPhrase()).message(message).path(req.getRequestURI()).build();
    }

    private static String getWebRequestPath(WebRequest request) {
        return request instanceof ServletWebRequest servletWebRequest ? servletWebRequest.getRequest().getRequestURI() : "";
    }
}
