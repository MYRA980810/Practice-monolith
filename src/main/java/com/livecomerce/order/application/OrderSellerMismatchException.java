package com.livecomerce.order.application;

import com.livecomerce.shared.DomainException;
import org.springframework.http.HttpStatus;

import java.net.URI;
import java.util.UUID;

/** An item of one seller cannot be added to an open order that belongs to another seller. */
public class OrderSellerMismatchException extends DomainException {

    public OrderSellerMismatchException(UUID orderId) {
        super("Order " + orderId + " belongs to a different seller");
    }

    @Override
    public URI getType() {
        return URI.create("https://livecomerce.com/errors/order-seller-mismatch");
    }

    @Override
    public HttpStatus getStatus() {
        return HttpStatus.CONFLICT;
    }
}
