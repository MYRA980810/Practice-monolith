package com.livecomerce.notification.application.port.out;

import com.livecomerce.notification.domain.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LoadNotificationPort {

    Page<Notification> loadByUserId(UUID userId, Pageable pageable);

    Optional<Notification> loadById(UUID id);

    /** Highest {@code seq} among the user's notifications; {@code 0} when there are none. */
    long maxSeqByUserId(UUID userId);

    /** The user's notifications with {@code seq > afterSeq}, ascending by {@code seq}, at most {@code limit}. */
    List<Notification> loadByUserIdAfterSeq(UUID userId, long afterSeq, int limit);

    /**
     * The user's notifications with {@code seq <= seq} inside the replay overlap window: within the
     * last 50 {@code seq} values, or created up to 30 s before the user's own notification with that
     * {@code seq}. At most {@code limit}, the highest {@code seq} values; in no particular order.
     */
    List<Notification> loadOverlapAtOrBelowSeq(UUID userId, long seq, int limit);
}
