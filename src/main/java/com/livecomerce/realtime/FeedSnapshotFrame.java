package com.livecomerce.realtime;

/**
 * A feed snapshot ready to write as the {@code data:} of a {@code snapshot} event.
 *
 * @param version feed version the snapshot is at
 * @param json    the snapshot JSON, exactly as the legacy feed stream sends it
 */
public record FeedSnapshotFrame(long version, String json) {
}
