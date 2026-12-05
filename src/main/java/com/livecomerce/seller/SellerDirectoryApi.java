package com.livecomerce.seller;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Provided by {@code seller} (not implemented elsewhere): feeds the seller directory read-model.
 * Each owning module ({@code auth}: identity, {@code live}: active live, {@code review}: rating)
 * re-reads its own current data and pushes an absolute snapshot, so calls are idempotent and
 * tolerate duplicates and reordering. Each method writes only its owner's columns. JDK types only,
 * so callers add no new module dependency.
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

    /** @param activeLiveId the seller's LIVE/RECONNECTING live, or null when none */
    void syncLive(UUID sellerId, UUID activeLiveId);

    /** @param averageOrNull null when the seller has no reviews */
    void syncRating(UUID sellerId, BigDecimal averageOrNull, long count);
}
