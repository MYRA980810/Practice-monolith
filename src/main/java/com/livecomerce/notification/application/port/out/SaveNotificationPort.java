package com.livecomerce.notification.application.port.out;

import com.livecomerce.notification.domain.Notification;

public interface SaveNotificationPort {

    Notification save(Notification notification);

    /**
     * Inserts the notification unless one with the same {@code dedupeKey} already exists; never
     * throws on the duplicate, so a retried writer is safe.
     *
     * @return {@code true} when inserted, {@code false} when the key was already present
     * @throws IllegalArgumentException when the notification carries no {@code dedupeKey}
     */
    boolean saveIfAbsent(Notification notification);
}
