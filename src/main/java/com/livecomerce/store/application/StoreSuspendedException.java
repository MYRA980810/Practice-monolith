package com.livecomerce.store.application;

import com.livecomerce.shared.DomainException;
import org.springframework.http.HttpStatus;

import java.net.URI;

/** The public store page of a store suspended by the platform. Never carries the suspension reason. */
public class StoreSuspendedException extends DomainException {

    public static final String CODE = "STORE_SUSPENDED";

    public StoreSuspendedException(String slug) {
        super("Store suspended: " + slug);
    }

    @Override
    public URI getType() {
        return URI.create("https://livecomerce.com/errors/store-suspended");
    }

    @Override
    public HttpStatus getStatus() {
        return HttpStatus.NOT_FOUND;
    }

    @Override
    public String getCode() {
        return CODE;
    }
}
