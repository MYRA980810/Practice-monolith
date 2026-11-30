package com.livecomerce.order.application;

import com.livecomerce.shared.DomainException;
import org.springframework.http.HttpStatus;

import java.net.URI;

/** A seller/buyer order list was asked with a filter value it cannot honour. */
public class InvalidOrderFilterException extends DomainException {

    public static final String CODE = "INVALID_ORDER_FILTER";

    public InvalidOrderFilterException(String message) {
        super(message);
    }

    @Override
    public URI getType() {
        return URI.create("https://livecomerce.com/errors/invalid-order-filter");
    }

    @Override
    public HttpStatus getStatus() {
        return HttpStatus.BAD_REQUEST;
    }

    @Override
    public String getCode() {
        return CODE;
    }
}
