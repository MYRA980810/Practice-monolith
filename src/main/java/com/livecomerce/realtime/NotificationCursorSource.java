package com.livecomerce.realtime;

import java.util.List;
import java.util.UUID;

/**
 * Notification cursor positions and replay for the stream handshake; implemented by {@code notification}.
 */
public interface NotificationCursorSource {

    /** Highest notification {@code seq} of the user; {@code 0} when the user has none. May throw when the database is down. */
    long maxSeq(UUID userId);

    /**
     * The user's notifications to replay to a client reconnecting with cursor {@code n<afterSeq>}
     * (contract 3.5, D2/D3): the oldest {@code limit} with {@code seq > afterSeq}, plus the overlap
     * window below the cursor (at most {@code limit} rows, the closest below it), which brings back
     * rows that committed after a higher {@code seq} (R6). Ascending by {@code seq}, each notification once; never another user's. May throw when
     * the database is down.
     */
    ReplayPage loadForReplay(UUID userId, long afterSeq, int limit);

    /**
     * @param notices   notifications to replay, ascending by {@code seq}, without duplicates
     * @param truncated more than {@code limit} notifications follow the cursor: the client must reload
     *                  the history through REST. The overlap window never sets it.
     */
    record ReplayPage(List<PersonalNotice> notices, boolean truncated) {

        public ReplayPage {
            notices = List.copyOf(notices);
        }
    }
}
