package com.livecomerce.seller.api;

import com.livecomerce.seller.application.query.SellerProfileView;

import java.util.UUID;

/**
 * Public shape for {@code GET /api/sellers/{sellerId}/profile}. Every field is always present;
 * null means unknown (no data, or its source was unavailable for this request).
 */
record SellerProfileResponse(
        UUID sellerId,
        String displayName,
        String avatarUrl,
        String city,
        Long livesCount,
        Double averageRating,
        Long reviewCount,
        StoreSummary store
) {
    record StoreSummary(String slug, String name) {}

    static SellerProfileResponse from(SellerProfileView view) {
        var store = view.store() == null ? null : new StoreSummary(view.store().slug(), view.store().name());
        return new SellerProfileResponse(view.sellerId(), view.displayName(), view.avatarUrl(), view.city(),
                view.livesCount(), view.averageRating(), view.reviewCount(), store);
    }
}
