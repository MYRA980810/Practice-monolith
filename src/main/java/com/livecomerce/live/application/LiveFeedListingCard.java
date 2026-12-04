package com.livecomerce.live.application;

import jakarta.annotation.Nullable;

/**
 * An active live as listed by the paged feed ({@code GET /api/lives/active}): the stream card plus
 * fields only the listing carries. Kept apart from {@link LiveFeedCard}, which is also the feed
 * stream's payload, so adding listing fields never changes the stream events.
 */
public record LiveFeedListingCard(LiveFeedCard card, @Nullable String sellerAvatarUrl) {}
