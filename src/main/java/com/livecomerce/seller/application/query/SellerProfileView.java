package com.livecomerce.seller.application.query;

import java.util.Map;
import java.util.UUID;

/**
 * A seller's public profile. A null field means "unknown": either the seller has no such data
 * (city, store, averageRating without reviews) or its source failed for this request
 * (livesCount, reviewCount, followersCount, isFollowing and ratingBreakdown are only null on
 * failure, never for "none").
 *
 * @param store           the seller's store while active and not suspended; null otherwise
 * @param isFollowing     whether the viewer follows the seller; false for an anonymous viewer
 * @param ratingBreakdown review count per star, always with the keys 1..5 in order (0 when none)
 */
public record SellerProfileView(
        UUID sellerId,
        String displayName,
        String avatarUrl,
        String city,
        Long livesCount,
        Double averageRating,
        Long reviewCount,
        StoreRef store,
        Long followersCount,
        Boolean isFollowing,
        Map<Integer, Long> ratingBreakdown
) {
    /** @param openForSales false while the store is temporarily closed */
    public record StoreRef(String slug, String name, boolean openForSales) {}
}
