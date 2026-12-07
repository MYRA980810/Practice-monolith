package com.livecomerce.seller;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Provided by {@code seller} (not implemented elsewhere): feeds the seller directory read-model.
 * Each owning module ({@code auth}: identity, {@code live}: active live, {@code review}: rating)
 * calls it from its own event listeners. Every write is an absolute snapshot of the owner's current
 * data, so calls are idempotent and tolerate duplicates and reordering. Each method writes only its
 * owner's columns. JDK types only, so callers add no new module dependency.
 */
public interface SellerDirectoryApi {

    /**
     * Identity as the seller should be listed.
     *
     * @param displayName the shown name (alias, else first + last name), null when there is none
     * @param eligible    active seller with a complete profile
     */
    record IdentitySnapshot(UUID sellerId, String displayName, String avatarUrl, String alias,
                            String firstName, String lastName, boolean eligible,
                            OffsetDateTime createdAt) {}

    void syncIdentity(IdentitySnapshot snapshot);

    /**
     * Re-reads the seller's active live through {@link LoadSellerActiveLivePort} and stores it. The
     * read and the write run in one transaction under a per-seller advisory lock, so a sync that
     * read older data can never commit after one that read newer data. Requires READ COMMITTED
     * (the PostgreSQL default): the read must see whatever the previous lock holder committed.
     */
    void syncLive(UUID sellerId);

    /**
     * Re-reads the seller's rating aggregate through {@link LoadSellerRatingPort} and stores it (no
     * average when the seller has no reviews), serialized per seller like {@link #syncLive}.
     */
    void syncRating(UUID sellerId);
}
