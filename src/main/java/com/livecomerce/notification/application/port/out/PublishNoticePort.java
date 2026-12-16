package com.livecomerce.notification.application.port.out;

import com.livecomerce.notification.domain.Notification;

/** Pushes a saved notification to its owner's live connections once the saving transaction commits. */
public interface PublishNoticePort {

    /**
     * Schedules the publication for the commit of the current transaction (immediately when there is
     * none). Never throws because of the transport: the row is already saved and a reconnecting
     * client recovers it by replay.
     */
    void publishAfterCommit(Notification notification);
}
