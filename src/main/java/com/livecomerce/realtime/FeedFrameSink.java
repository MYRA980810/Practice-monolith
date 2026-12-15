package com.livecomerce.realtime;

/**
 * Receives every feed change on every instance and forwards it to the buyers connected to the
 * unified stream; implemented by {@code realtime}, called by {@code live}. Must not block: it is
 * called on the feed's Pub/Sub listener thread.
 */
public interface FeedFrameSink {

    void deliver(FeedFrame frame);
}
