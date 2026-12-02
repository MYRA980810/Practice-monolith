package com.livecomerce.store.application.port.in;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** A store's follower numbers, which are its owner's seller-follow numbers. */
public interface GetStoreFollowersUseCase {

    /** {@code ownerId} is null for an unknown store (then the count is 0). */
    record StoreFollowerCount(UUID ownerId, long followerCount) {}

    /** {@code ownerId} is null for an unknown store (then following is false). */
    record StoreFollowingStatus(UUID ownerId, boolean following) {}

    /** For the deprecated store endpoint: one store load, the owner is returned for its Link header. */
    StoreFollowerCount getFollowerCount(UUID storeId);

    /**
     * For the deprecated store endpoint: one store load, the owner is returned for its Link header.
     * {@code userId} is null for an anonymous visitor (always not following).
     */
    StoreFollowingStatus getFollowingStatus(UUID storeId, UUID userId);

    /** Batch lookup for store cards and cross-module callers (e.g. the ranking job in {@code analytics}). */
    Map<UUID, Long> getFollowerCounts(Collection<UUID> storeIds);
}
