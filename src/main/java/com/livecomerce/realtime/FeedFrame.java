package com.livecomerce.realtime;

/**
 * One change of the active-lives feed, ready to write to the buyers' streams.
 *
 * @param seq    feed version right after the change: a connection at version {@code V} sends only {@code seq > V}
 * @param type   SSE event name ({@code live-added}, {@code live-removed}, {@code resync})
 * @param json   the event JSON, exactly as the legacy feed stream sends it
 * @param resync the feed was rebuilt: the frame is sent without {@code id:} and the connection is closed
 */
public record FeedFrame(long seq, String type, String json, boolean resync) {
}
