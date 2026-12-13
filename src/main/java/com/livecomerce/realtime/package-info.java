/**
 * Per-user real-time delivery over SSE ({@code GET /api/stream}): the stream ticket that lets a
 * browser open the stream without a Bearer header, the connection registry with the composite
 * cursor, the routing of feed frames to buyers and (in later work units) of personal notices.
 * Depends on no business module: it is the lower layer. Every piece of data it does not own comes
 * through a port declared in this package and implemented by the module that owns that data
 * ({@code auth} implements {@link com.livecomerce.realtime.StreamTicketPort}; {@code live}
 * implements {@link com.livecomerce.realtime.FeedSnapshotSource} and feeds
 * {@link com.livecomerce.realtime.FeedFrameSink}; {@code notification} implements
 * {@link com.livecomerce.realtime.NotificationCursorSource}).
 */
@org.springframework.modulith.ApplicationModule(displayName = "Realtime")
package com.livecomerce.realtime;
