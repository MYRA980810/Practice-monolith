package com.livecomerce.seller.api;

import com.livecomerce.seller.application.query.FollowedSellerView;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One entry of {@code GET /api/buyer/followed-sellers}; name and avatar may be null. */
record FollowedSellerResponse(UUID sellerId, String displayName, String avatarUrl, OffsetDateTime followedAt) {

    static FollowedSellerResponse from(FollowedSellerView view) {
        return new FollowedSellerResponse(view.sellerId(), view.displayName(), view.avatarUrl(), view.followedAt());
    }
}
