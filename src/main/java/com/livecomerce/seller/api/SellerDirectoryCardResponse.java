package com.livecomerce.seller.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.livecomerce.seller.application.query.SellerDirectoryCardView;

import java.util.UUID;

/**
 * One card of {@code GET /api/sellers}. Every field is always present. {@code averageRating} is
 * null when the seller has no reviews (else rounded to 2 decimals); {@code followersCount} is null
 * only when its source was unavailable for this request; {@code store} is null when the seller has
 * no publicly visible store (none, deactivated or suspended) or the store source was unavailable.
 * {@code live} is always an object: {@code liveId} is null when {@code isLive} is false.
 */
record SellerDirectoryCardResponse(
        UUID sellerId,
        String displayName,
        String avatarUrl,
        Double averageRating,
        long reviewCount,
        Long followersCount,
        LiveSummary live,
        StoreSummary store
) {
    record LiveSummary(@JsonProperty("isLive") boolean isLive, UUID liveId) {}

    record StoreSummary(String slug, String name) {}

    static SellerDirectoryCardResponse from(SellerDirectoryCardView view) {
        var store = view.store() == null ? null : new StoreSummary(view.store().slug(), view.store().name());
        return new SellerDirectoryCardResponse(view.sellerId(), view.displayName(), view.avatarUrl(),
                view.averageRating(), view.reviewCount(), view.followersCount(),
                new LiveSummary(view.liveId() != null, view.liveId()), store);
    }
}
