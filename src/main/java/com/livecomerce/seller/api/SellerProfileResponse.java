package com.livecomerce.seller.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.livecomerce.seller.application.query.SellerProfileView;

import java.util.Map;
import java.util.UUID;

/**
 * Public shape for {@code GET /api/sellers/{sellerId}/profile}. Every field is always present;
 * null means unknown (no data, or its source was unavailable for this request).
 * {@code store} is null when the seller has no store or it is deactivated or suspended; a
 * temporarily closed store is present with {@code openForSales: false}.
 * {@code ratingBreakdown} maps each star "1".."5" to its review count.
 */
record SellerProfileResponse(
        UUID sellerId,
        String displayName,
        String avatarUrl,
        String city,
        Long livesCount,
        Double averageRating,
        Long reviewCount,
        StoreSummary store,
        Long followersCount,
        @JsonProperty("isFollowing") Boolean isFollowing,
        Map<Integer, Long> ratingBreakdown
) {
    record StoreSummary(String slug, String name, boolean openForSales) {}

    static SellerProfileResponse from(SellerProfileView view) {
        var store = view.store() == null ? null
                : new StoreSummary(view.store().slug(), view.store().name(), view.store().openForSales());
        return new SellerProfileResponse(view.sellerId(), view.displayName(), view.avatarUrl(), view.city(),
                view.livesCount(), view.averageRating(), view.reviewCount(), store,
                view.followersCount(), view.isFollowing(), view.ratingBreakdown());
    }
}
