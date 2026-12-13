package com.livecomerce.live.api;

import com.livecomerce.live.domain.Live;
import jakarta.annotation.Nullable;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

public record LiveResponse(
        UUID id,
        UUID sellerId,
        String title,
        String status,
        @Nullable String agoraChannelId,
        @Nullable String thumbnailUrl,
        @Nullable Instant scheduledAt,
        @Nullable Instant startedAt,
        @Nullable Instant endedAt,
        int peakViewers,
        int displayDurationSeconds,
        OffsetDateTime createdAt,
        @Nullable String ivsPlaybackUrl,
        @Nullable UUID categoryId,
        @Nullable String cancellationReason
) {
    public static LiveResponse from(Live live) {
        return new LiveResponse(
                live.getId(),
                live.getSellerId(),
                live.getTitle(),
                live.getStatus().getCode(),
                live.getAgoraChannelId(),
                live.getThumbnailUrl(),
                live.getScheduledAt(),
                live.getStartedAt(),
                live.getEndedAt(),
                live.getPeakViewers(),
                live.getDisplayDurationSeconds(),
                live.getCreatedAt(),
                live.getIvsPlaybackUrl(),
                live.getCategoryId(),
                live.getCancellationReason() == null ? null : live.getCancellationReason().name()
        );
    }
}
