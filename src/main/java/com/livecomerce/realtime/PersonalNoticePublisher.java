package com.livecomerce.realtime;

/**
 * Hands a committed notification to every instance so each can write it to the matching open
 * connections; implemented by {@code realtime}, called by {@code notification} once the row is
 * committed. May throw when the transport is down: the caller must not let that fail its own work,
 * since the notice is still in the database and a reconnecting client recovers it by replay.
 */
public interface PersonalNoticePublisher {

    void publish(PersonalNotice notice);
}
