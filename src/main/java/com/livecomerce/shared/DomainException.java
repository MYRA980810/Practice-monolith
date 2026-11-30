package com.livecomerce.shared;

import org.springframework.http.HttpStatus;

import java.net.URI;

public abstract class DomainException extends RuntimeException {

    protected DomainException(String message) {
        super(message);
    }

    public abstract URI getType();

    public abstract HttpStatus getStatus();

    /** Optional machine-readable error code, exposed as the problem's {@code code} property. */
    public String getCode() {
        return null;
    }
}
