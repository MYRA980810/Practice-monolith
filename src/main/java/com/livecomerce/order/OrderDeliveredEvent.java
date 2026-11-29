package com.livecomerce.order;

import com.livecomerce.order.domain.SalesChannel;

import java.util.UUID;

/**
 * @param storeId      the attributed store; may be null for a LIVE order of a store-less seller
 * @param sellerId     who sold the order (always set)
 * @param salesChannel where it was sold
 */
public record OrderDeliveredEvent(
        UUID orderId,
        UUID buyerId,
        UUID storeId,
        UUID sellerId,
        SalesChannel salesChannel
) {}
