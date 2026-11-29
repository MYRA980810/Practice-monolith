package com.livecomerce.order.application;

import com.livecomerce.shared.DomainException;
import org.springframework.http.HttpStatus;

import java.net.URI;
import java.util.UUID;

/**
 * The authenticated seller is not the order's seller ({@code orders.seller_id}). 403 like every
 * other ownership check in the codebase ({@link OrderNotOwnedByBuyerException}, the live, review,
 * notification and analytics "not owned" errors); order ids are random UUIDs, so a 403 does not
 * make them enumerable.
 */
public class OrderNotOwnedBySellerException extends DomainException {

    public OrderNotOwnedBySellerException(UUID orderId, UUID sellerId) {
        super("Order %s does not belong to seller %s".formatted(orderId, sellerId));
    }

    @Override
    public URI getType() {
        return URI.create("https://livecomerce.com/errors/order-not-owned-by-seller");
    }

    @Override
    public HttpStatus getStatus() {
        return HttpStatus.FORBIDDEN;
    }
}
