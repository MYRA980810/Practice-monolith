package com.livecomerce.order.application;

import com.livecomerce.shared.DomainException;
import org.springframework.http.HttpStatus;

import java.net.URI;
import java.util.UUID;

/**
 * The store a STORE order would be placed against does not exist or is not open for sales
 * (deactivated, suspended or temporarily closed).
 */
public class StoreNotOpenException extends DomainException {

    public StoreNotOpenException(UUID storeId) {
        super("Store %s is not open for sales".formatted(storeId));
    }

    @Override
    public URI getType() {
        return URI.create("https://livecomerce.com/errors/store-not-open");
    }

    @Override
    public HttpStatus getStatus() {
        return HttpStatus.UNPROCESSABLE_ENTITY;
    }
}
