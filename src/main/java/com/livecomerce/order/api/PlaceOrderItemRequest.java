package com.livecomerce.order.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;

import java.util.UUID;

/**
 * A store purchase: the buyer only picks the product, the variant and the quantity. The store,
 * seller, name, price and currency are resolved server-side, so any such field sent by a client is
 * ignored.
 *
 * <p>{@code liveSessionId} is rejected (400) instead of ignored: silently dropping it would turn a
 * stale client's live purchase into a store order. Live purchases go through
 * {@code POST /api/lives/{liveId}/buy}.
 */
public record PlaceOrderItemRequest(
        @Null(message = "live purchases go through POST /api/lives/{liveId}/buy") UUID liveSessionId,
        @NotNull UUID productId,
        @NotNull UUID variantId,
        @Min(1) int quantity
) {}
