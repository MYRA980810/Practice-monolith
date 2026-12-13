package com.livecomerce.realtime;

/**
 * The active-lives feed as {@code realtime} needs it to run a stream handshake; implemented by
 * {@code live}, which owns the feed. {@code realtime} never deserializes feed types: it gets the
 * version and the snapshot already serialized.
 */
public interface FeedSnapshotSource {

    /** Current feed version; {@code 0} when the feed has never been built. May throw when the feed store is down. */
    long currentVersion();

    /** The whole feed with viewer counts filled, serialized once. May throw when the feed store is down. */
    FeedSnapshotFrame snapshot();
}
