package com.livecomerce.order.application;

import com.livecomerce.shared.DomainException;
import org.springframework.http.HttpStatus;

import java.net.URI;
import java.util.UUID;

/**
 * The product is being sold in an active live right now, so it cannot be bought from the store
 * (parity with the cart's {@code LIVE_EXCLUSIVE} rejection). 409: a temporary state conflict that
 * resolves once the live ends.
 */
public class ProductLiveExclusiveException extends DomainException {

    public ProductLiveExclusiveException(UUID productId) {
        super("Product %s is being sold in an active live and can only be bought there".formatted(productId));
    }

    @Override
    public URI getType() {
        return URI.create("https://livecomerce.com/errors/product-live-exclusive");
    }

    @Override
    public HttpStatus getStatus() {
        return HttpStatus.CONFLICT;
    }
}
