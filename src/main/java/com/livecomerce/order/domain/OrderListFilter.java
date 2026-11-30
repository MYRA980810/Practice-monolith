package com.livecomerce.order.domain;

import java.time.OffsetDateTime;
import java.util.Set;

/**
 * Optional filters of an order list. Every {@code null}/empty value matches everything.
 *
 * <ul>
 *   <li>{@code channel}: the order's {@link SalesChannel}.</li>
 *   <li>{@code statuses}: the order's status is any of them.</li>
 *   <li>{@code from}/{@code to}: a half-open range on {@code createdAt},
 *       {@code from <= createdAt < to}; when both are set {@code from} must be before {@code to}.</li>
 * </ul>
 */
public record OrderListFilter(SalesChannel channel, Set<OrderStatus> statuses, OffsetDateTime from, OffsetDateTime to) {

    public OrderListFilter {
        statuses = statuses == null || statuses.isEmpty() ? Set.of() : Set.copyOf(statuses);
        if (from != null && to != null && !from.isBefore(to)) {
            throw new IllegalArgumentException("'from' must be before 'to'");
        }
    }

    /** No filter: every order of the party. */
    public static OrderListFilter none() {
        return new OrderListFilter(null, Set.of(), null, null);
    }
}
