package com.livecomerce.seller;

import java.util.Optional;
import java.util.UUID;

/** Implemented by {@code live}: the live the seller directory shows the seller as being on. */
public interface LoadSellerActiveLivePort {

    /**
     * The seller's LIVE or RECONNECTING live with the most recent {@code startedAt} (unstarted last),
     * ties broken by id descending: the same rule as the V70 directory backfill. Empty when none.
     * A fresh database read (never a cached entity): it runs under the directory's per-seller lock.
     */
    Optional<UUID> loadActiveLiveId(UUID sellerId);
}
