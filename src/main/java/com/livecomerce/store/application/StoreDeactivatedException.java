package com.livecomerce.store.application;

import com.livecomerce.shared.DomainException;
import org.springframework.http.HttpStatus;

import java.net.URI;

/** The public store page of a store its seller deactivated ({@code DELETE /api/stores/me}). */
public class StoreDeactivatedException extends DomainException {

    public static final String CODE = "STORE_DEACTIVATED";

    public StoreDeactivatedException(String slug) {
        super("Store deactivated: " + slug);
    }

    @Override
    public URI getType() {
        return URI.create("https://livecomerce.com/errors/store-deactivated");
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
