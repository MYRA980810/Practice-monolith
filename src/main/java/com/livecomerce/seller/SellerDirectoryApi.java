package com.livecomerce.seller;

import java.util.UUID;

/**
 * Provided by {@code seller} (not implemented elsewhere): feeds the seller directory read-model.
 * Each owning module ({@code auth}: identity, {@code live}: active live, {@code review}: rating)
 * calls it from its own event listeners with only the seller's id. The directory then re-reads that
 * owner's current data through the owner's port and stores it as an absolute snapshot, so calls are
 * idempotent and tolerate duplicates and reordering. Each method writes only its owner's columns.
 *
 * <p>Every sync runs its read and its write in one transaction under a per-seller advisory lock
 * (one lock per owner), so a sync that read older data can never commit after one that read newer
 * data. Requires READ COMMITTED (the PostgreSQL default): the read must see whatever the previous
 * lock holder committed. Each returns whether the stored row actually changed.
 */
public interface SellerDirectoryApi {

    /**
     * Re-reads the seller's identity through {@link LoadSellerDirectoryIdentityPort} and stores it.
     * When the user is no longer a seller an existing row is only hidden; none is created.
     */
    boolean syncIdentity(UUID sellerId);

    /** Re-reads the seller's active live through {@link LoadSellerActiveLivePort} and stores it. */
    boolean syncLive(UUID sellerId);

    /**
     * Re-reads the seller's rating aggregate through {@link LoadSellerRatingPort} and stores it (no
     * average when the seller has no reviews).
     */
    boolean syncRating(UUID sellerId);
}
