package com.livecomerce.seller;

import java.util.Optional;
import java.util.UUID;

/** Implemented by {@code store}. */
public interface LoadSellerStorePort {

    record SellerStore(String slug, String name) {}

    /**
     * The seller's store only while it is open for sales: active, not suspended and not
     * temporarily closed. Empty when the seller has no store or it is not open for sales.
     */
    Optional<SellerStore> loadStoreOpenForSales(UUID sellerId);
}
