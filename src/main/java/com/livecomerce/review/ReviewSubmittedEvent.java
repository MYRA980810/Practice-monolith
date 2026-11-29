package com.livecomerce.review;

import java.util.UUID;

/**
 * @param sellerId the seller the review belongs to (always set)
 * @param storeId  the order's store, informational only; null for a store-less seller's order
 */
public record ReviewSubmittedEvent(UUID orderId, UUID sellerId, UUID storeId, UUID buyerId) {}
