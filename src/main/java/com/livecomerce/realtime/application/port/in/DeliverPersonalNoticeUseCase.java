package com.livecomerce.realtime.application.port.in;

import com.livecomerce.realtime.PersonalNotice;

/**
 * Writes a notice to the connections of its owner open on this instance. Must not block: it is
 * called on the Redis Pub/Sub listener thread.
 */
public interface DeliverPersonalNoticeUseCase {

    void deliverNotice(PersonalNotice notice);
}
