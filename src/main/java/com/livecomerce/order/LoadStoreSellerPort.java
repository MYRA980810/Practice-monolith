package com.livecomerce.order;

import java.util.Optional;
import java.util.UUID;

/**
 * Resolves the seller (owner) of a store so {@code order} can stamp a STORE order with its
 * seller server-side. Owned by {@code order} and implemented by the {@code store} module, so
 * {@code order} never depends on {@code store} (same shape as {@code live.LoadSellerNamesPort}
 * implemented in {@code auth}).
 */
public interface LoadStoreSellerPort {

    /** The store owner's user id; empty if the store does not exist. */
    Optional<UUID> findSellerIdByStoreId(UUID storeId);
}
