package com.livecomerce.live;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Published inside the live-purchase transaction once the order is placed; listeners run after it
 * commits. {@code sellerId} and {@code liveId} come from the live the product belongs to, never
 * from the request. {@code totalAmount} = price snapshot x quantity.
 */
public record LiveOrderConfirmedEvent(
        UUID orderId,
        UUID liveId,
        UUID sellerId,
        UUID liveProductId,
        String productName,
        int quantity,
        BigDecimal totalAmount,
        String currency
) {}
