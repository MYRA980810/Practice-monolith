package com.livecomerce.seller.application.query;

import java.time.OffsetDateTime;
import java.util.UUID;

/** {@code displayName}/{@code avatarUrl} are null when the seller has none or is no longer active. */
public record FollowedSellerView(UUID sellerId, String displayName, String avatarUrl, OffsetDateTime followedAt) {}
