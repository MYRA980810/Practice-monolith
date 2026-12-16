package com.livecomerce.notification.infrastructure.realtime;

import com.livecomerce.notification.application.port.out.LoadNotificationPort;
import com.livecomerce.notification.domain.Notification;
import com.livecomerce.realtime.NotificationCursorSource;
import com.livecomerce.realtime.PersonalNotice;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.UUID;

/** Notification cursor positions and replay for the unified stream handshake. */
@Component
@RequiredArgsConstructor
class NotificationCursorAdapter implements NotificationCursorSource {

    private final LoadNotificationPort loadNotificationPort;

    @Override
    public long maxSeq(UUID userId) {
        return loadNotificationPort.maxSeqByUserId(userId);
    }

    /**
     * Two reads: the new rows (one more than {@code limit}, only to tell whether more follow) and the
     * overlap window below the cursor (at most {@code limit} rows, the closest below it). Merged by id,
     * so a row is never replayed twice, and sorted by {@code seq}. Only the new rows can make the page
     * truncated.
     */
    @Override
    public ReplayPage loadForReplay(UUID userId, long afterSeq, int limit) {
        var newer = loadNotificationPort.loadByUserIdAfterSeq(userId, afterSeq, limit + 1);
        boolean truncated = newer.size() > limit;
        var overlap = loadNotificationPort.loadOverlapAtOrBelowSeq(userId, afterSeq, limit);

        var byId = new LinkedHashMap<UUID, Notification>();
        overlap.forEach(notification -> byId.putIfAbsent(notification.getId(), notification));
        newer.stream().limit(limit).forEach(notification -> byId.putIfAbsent(notification.getId(), notification));
        var notices = byId.values().stream()
                .map(PersonalNotices::of)
                .sorted(Comparator.comparingLong(PersonalNotice::seq))
                .toList();
        return new ReplayPage(notices, truncated);
    }
}
