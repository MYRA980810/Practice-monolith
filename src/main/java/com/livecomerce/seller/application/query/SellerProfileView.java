package com.livecomerce.seller.application.query;

import java.util.UUID;

/**
 * A seller's public profile. A null field means "unknown": either the seller has no such data
 * (city, store, averageRating without reviews) or its source failed for this request
 * (livesCount and reviewCount are only null on failure, never for "none").
 */
public record SellerProfileView(
        UUID sellerId,
        String displayName,
        String avatarUrl,
        String city,
        Long livesCount,
        Double averageRating,
        Long reviewCount,
        StoreRef store
) {
    public record StoreRef(String slug, String name) {}
}
