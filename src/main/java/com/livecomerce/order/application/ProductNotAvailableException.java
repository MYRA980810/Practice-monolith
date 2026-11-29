package com.livecomerce.order.application;

import com.livecomerce.shared.DomainException;
import org.springframework.http.HttpStatus;

import java.net.URI;
import java.util.UUID;

/**
 * The product referenced in a store purchase cannot be bought: it does not exist, the variant is
 * not one of its variants, it is deactivated or paused, or the catalog could not be read
 * (fail-closed). One error for all cases, 422 like {@code live}'s
 * {@code CatalogProductNotAvailableException}: the referenced entity is unusable.
 */
public class ProductNotAvailableException extends DomainException {

    public ProductNotAvailableException(UUID productId, UUID variantId) {
        super("Product %s (variant %s) is not available for purchase".formatted(productId, variantId));
    }

    @Override
    public URI getType() {
        return URI.create("https://livecomerce.com/errors/product-not-available");
    }

    @Override
    public HttpStatus getStatus() {
        return HttpStatus.UNPROCESSABLE_ENTITY;
    }
}
