package com.livecomerce.seller.api;

import com.livecomerce.seller.application.query.FollowerView;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One entry of {@code GET /api/sellers/{sellerId}/followers}; name and avatar may be null. */
record FollowerResponse(UUID userId, String displayName, String avatarUrl, OffsetDateTime followedAt) {

    static FollowerResponse from(FollowerView view) {
        return new FollowerResponse(view.userId(), view.displayName(), view.avatarUrl(), view.followedAt());
    }
}
