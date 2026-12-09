package com.livecomerce.live;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * {@code wasLive} is {@code true} when the live was LIVE or RECONNECTING right
 * before it was cancelled: consumers that projected a "live now" state on
 * {@link LiveStartedEvent} must clear it just like on {@link LiveEndedEvent}.
 * {@code occurredAt} is the live's own cancellation timestamp (its {@code
 * updatedAt}), not publish time, so it can be ordered against the matching
 * {@link LiveStartedEvent}. {@code noShow} is {@code true} when the system cancelled a SCHEDULED
 * live its seller never started within the no-show grace window (always with {@code wasLive}
 * {@code false}), and {@code false} when the seller cancelled it.
 */
public record LiveCancelledEvent(
        UUID liveId,
        UUID sellerId,
        String title,
        List<UUID> subscriberIds,
        boolean wasLive,
        Instant occurredAt,
        boolean noShow
) {}
