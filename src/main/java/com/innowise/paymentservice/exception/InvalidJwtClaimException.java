package com.innowise.paymentservice.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class InvalidJwtClaimException extends ResponseStatusException {

    public InvalidJwtClaimException(String message) {
        super(HttpStatus.UNAUTHORIZED, message);
    }
}
