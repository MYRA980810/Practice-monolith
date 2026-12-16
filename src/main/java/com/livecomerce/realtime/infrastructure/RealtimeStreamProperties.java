package com.livecomerce.realtime.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code realtime.stream.*}: the unified {@code GET /api/stream}. Defaults equal the legacy
 * {@code live.feed.sse.*} ones. {@code timeoutMs} is passed to the {@code SseEmitter}, and
 * Spring MVC applies an emitter's own timeout to its request, overriding
 * {@code spring.mvc.async.request-timeout} (which only applies when the emitter sets none).
 *
 * @param timeoutMs                emitter lifetime, under Railway's 15 min request cap
 * @param pingMs                   {@code : ping} comment interval
 * @param virtualThreads           run the fan-out/ping executor on a virtual thread
 * @param maxConnectionsPerUser    open streams one user may hold on this instance; the next one gets 429
 * @param handshakeRetryMs         {@code retry:} of the resync closing a handshake that couldn't read the feed
 * @param handshakeRetryJitterMs   random jitter added to {@code handshakeRetryMs}
 * @param replayLimit              notifications after the reconnect cursor replayed at most (D2); more set
 *                                 {@code ready.truncated}
 */
@ConfigurationProperties(prefix = "realtime.stream")
public record RealtimeStreamProperties(
        @DefaultValue("840000") long timeoutMs,
        @DefaultValue("20000") long pingMs,
        @DefaultValue("false") boolean virtualThreads,
        @DefaultValue("5") int maxConnectionsPerUser,
        @DefaultValue("15000") long handshakeRetryMs,
        @DefaultValue("5000") long handshakeRetryJitterMs,
        @DefaultValue("100") int replayLimit) {
}
