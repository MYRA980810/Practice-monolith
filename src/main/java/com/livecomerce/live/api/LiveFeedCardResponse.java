package com.livecomerce.live.api;

import com.livecomerce.live.application.LiveFeedListingCard;
import jakarta.annotation.Nullable;

import java.time.Instant;
import java.util.UUID;

public record LiveFeedCardResponse(
        UUID id,
        UUID sellerId,
        String title,
        @Nullable String sellerName,
        @Nullable String sellerAvatarUrl,
        @Nullable String thumbnailUrl,
        long currentViewers,
        Instant startedAt,
        @Nullable UUID categoryId
) {
    public static LiveFeedCardResponse from(LiveFeedListingCard listed) {
        var card = listed.card();
        return new LiveFeedCardResponse(
                card.id(),
                card.sellerId(),
                card.title(),
                card.sellerName(),
                listed.sellerAvatarUrl(),
                card.thumbnailUrl(),
                card.currentViewers(),
                card.startedAt(),
                card.categoryId()
        );
    }
}
