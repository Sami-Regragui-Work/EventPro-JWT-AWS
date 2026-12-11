package com.eventpro.exception.conflict;

public class DuplicateEmailException extends ConflictException {
    public DuplicateEmailException(String message) {
        super(message);
    }

    public DuplicateEmailException() {
        this("Email is already registered");
    }
}
