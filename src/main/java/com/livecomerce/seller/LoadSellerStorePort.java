package com.livecomerce.seller;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Implemented by {@code store}. */
public interface LoadSellerStorePort {

    /** @param openForSales false while the store is temporarily closed */
    record SellerStore(String slug, String name, boolean openForSales) {}

    /**
     * The seller's store when it is publicly visible: active and not suspended. A temporarily
     * closed store is still returned, with {@code openForSales = false}. Empty when the seller has
     * no store, or it is deactivated or suspended.
     */
    Optional<SellerStore> loadPublicStore(UUID sellerId);

    /**
     * {@link #loadPublicStore} for many sellers in one lookup: sellers without a publicly visible
     * store are absent from the result.
     */
    Map<UUID, SellerStore> loadPublicStores(Collection<UUID> sellerIds);
}
