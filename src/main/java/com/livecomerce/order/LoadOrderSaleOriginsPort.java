package com.livecomerce.order;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Owned and implemented by {@code order}, called by {@code review} to show where each reviewed
 * order was bought. Owned here (like {@link LoadOrderForReviewPort}) so that {@code order} never
 * depends on {@code review}. Declares its own {@link SaleOrigin.Channel} instead of exposing the
 * internal {@code order.domain.SalesChannel}.
 */
public interface LoadOrderSaleOriginsPort {

    /** @param liveId the live the order was bought in; null for {@link Channel#STORE} orders */
    record SaleOrigin(Channel channel, UUID liveId) {
        public enum Channel { LIVE, STORE }
    }

    /** One query for all ids; unknown ids are absent from the result. */
    Map<UUID, SaleOrigin> loadSaleOrigins(Collection<UUID> orderIds);
}
