package com.livecomerce.order.domain;

/**
 * Where an order was sold. Persisted as its name in {@code orders.sales_channel}
 * (CHECK-constrained to these values).
 *
 * <ul>
 *   <li>{@link #LIVE} — bought during a live; the seller is the live's seller.</li>
 *   <li>{@link #STORE} — bought from a store (cart checkout); the seller is the store owner.</li>
 * </ul>
 */
public enum SalesChannel {
    LIVE,
    STORE
}
