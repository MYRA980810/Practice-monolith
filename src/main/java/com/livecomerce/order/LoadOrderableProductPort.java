package com.livecomerce.order;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads a catalog product variant so a STORE order item is priced, named and attributed to its
 * store from the source of truth instead of from the buyer's request. Owned by {@code order} and
 * implemented by the {@code catalog} module (which already depends on {@code order}), so
 * {@code order} never depends on {@code catalog} — same shape as {@link LoadStoreSellerPort}.
 */
public interface LoadOrderableProductPort {

    /**
     * @param unitPrice             the variant's price override if it defines one, otherwise the
     *                              product's base price
     * @param exclusiveToActiveLive the product is being sold in an active live right now, so it
     *                              can only be bought there (same rule as the cart's LIVE_EXCLUSIVE)
     */
    record OrderableProduct(
            UUID productId,
            UUID variantId,
            UUID storeId,
            String name,
            BigDecimal unitPrice,
            String currency,
            boolean active,
            boolean paused,
            boolean exclusiveToActiveLive
    ) {}

    /**
     * Fail-closed: empty when the product or the variant does not exist, the variant is not one of
     * the product's, or any signal (price, live exclusivity) could not be resolved.
     */
    Optional<OrderableProduct> findOrderable(UUID productId, UUID variantId);
}
