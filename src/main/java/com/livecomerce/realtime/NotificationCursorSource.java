package com.livecomerce.realtime;

import java.util.UUID;

/**
 * Notification cursor positions for the stream handshake; implemented by {@code notification}.
 */
public interface NotificationCursorSource {

    /** Highest notification {@code seq} of the user; {@code 0} when the user has none. May throw when the database is down. */
    long maxSeq(UUID userId);
}
