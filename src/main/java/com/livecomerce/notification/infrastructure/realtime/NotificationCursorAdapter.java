package com.livecomerce.notification.infrastructure.realtime;

import com.livecomerce.notification.application.port.out.LoadNotificationPort;
import com.livecomerce.realtime.NotificationCursorSource;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Notification cursor positions for the unified stream handshake. */
@Component
@RequiredArgsConstructor
class NotificationCursorAdapter implements NotificationCursorSource {

    private final LoadNotificationPort loadNotificationPort;

    @Override
    public long maxSeq(UUID userId) {
        return loadNotificationPort.maxSeqByUserId(userId);
    }
}
