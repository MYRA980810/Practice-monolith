package com.livecomerce.notification.infrastructure.realtime;

import com.livecomerce.notification.domain.Notification;
import com.livecomerce.realtime.PersonalNotice;

/** Maps a persisted notification to the stream envelope, live or replayed alike. */
final class PersonalNotices {

    private PersonalNotices() {
    }

    /** The notification must have its {@code seq}: flushed, or loaded from the database. */
    static PersonalNotice of(Notification notification) {
        return new PersonalNotice(notification.getUserId(), notification.getId(), notification.getSeq(),
                notification.getType(), notification.getLiveId(), notification.getCreatedAt(),
                notification.isRead(), notification.getPayload());
    }
}
