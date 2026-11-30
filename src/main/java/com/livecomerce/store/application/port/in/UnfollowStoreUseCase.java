package com.livecomerce.store.application.port.in;

import java.util.Optional;
import java.util.UUID;

/** Deprecated store unfollow: unfollows the store owner's seller account. */
public interface UnfollowStoreUseCase {

    /** @return the store owner; empty for an unknown store (a no-op) */
    Optional<UUID> unfollow(UUID storeId, UUID userId);
}
