package com.livecomerce.store.application.port.in;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** A store's follower numbers, which are its owner's seller-follow numbers. */
public interface GetStoreFollowersUseCase {

    /** @deprecated use the seller endpoint; kept for the deprecated store endpoint. */
    @Deprecated
    long getFollowerCount(UUID storeId);

    /** @deprecated use the seller endpoint; kept for the deprecated store endpoint. */
    @Deprecated
    boolean isFollowing(UUID storeId, UUID userId);

    /** Batch lookup for store cards and cross-module callers (e.g. the ranking job in {@code analytics}). */
    Map<UUID, Long> getFollowerCounts(Collection<UUID> storeIds);

    /** The seller who owns the store, for the deprecated endpoints' successor link. */
    Optional<UUID> findOwnerId(UUID storeId);
}
