package com.livecomerce.order.domain;

import java.util.UUID;

/**
 * @param storeId      the attributed store; may be null for a LIVE order of a store-less seller
 * @param sellerId     who sold the order (always set)
 * @param salesChannel where it was sold
 */
public record OrderFinalizedEvent(
        UUID orderId,
        UUID buyerId,
        UUID storeId,
        UUID sellerId,
        SalesChannel salesChannel,
        OrderStatus status
) {}
