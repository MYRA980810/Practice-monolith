package com.livecomerce.order.domain;

/** A seller/buyer order list was asked with a filter value it cannot honour (mapped to 400). */
public class InvalidOrderFilterException extends RuntimeException {

    public static final String CODE = "INVALID_ORDER_FILTER";

    public InvalidOrderFilterException(String message) {
        super(message);
    }
}
