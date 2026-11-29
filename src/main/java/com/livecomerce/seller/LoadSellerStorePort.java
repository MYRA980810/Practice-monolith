package com.livecomerce.seller;

import java.util.Optional;
import java.util.UUID;

/** Implemented by {@code store}. */
public interface LoadSellerStorePort {

    record SellerStore(String slug, String name) {}

    /** The seller's store, only while it is publicly listable; empty otherwise or when there is none. */
    Optional<SellerStore> loadListedStore(UUID sellerId);
}
