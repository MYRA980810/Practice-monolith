package com.livecomerce.order;

import com.livecomerce.order.domain.SalesChannel;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Owned by {@code order} (not {@code review}) so that {@code order} never gains
 * an outgoing dependency on {@code review} — mirrors {@code LiveOrderFinalizePort}
 * (owned by order, called by live). {@code review} depends on {@code order} the
 * same one-way direction {@code catalog} and {@code live} already do; the reverse
 * (order depending on review) would close a cycle through catalog/live/store,
 * which already depend on order.
 */
public interface LoadOrderForReviewPort {

    record OrderLineForReview(UUID orderItemId, UUID productId) {}

    /**
     * @param storeId      the attributed store; may be null for a LIVE order of a store-less seller
     * @param sellerId     who sold the order (always set)
     * @param salesChannel where it was sold
     */
    record OrderForReview(
            UUID orderId,
            UUID buyerId,
            UUID storeId,
            UUID sellerId,
            SalesChannel salesChannel,
            boolean delivered,
            List<OrderLineForReview> items
    ) {}

    Optional<OrderForReview> loadForReview(UUID orderId);
}
