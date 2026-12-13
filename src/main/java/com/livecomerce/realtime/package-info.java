/**
 * Per-user real-time delivery over SSE ({@code /api/stream}): the stream ticket that lets a browser
 * open the stream without a Bearer header, and (in later work units) the connection registry, the
 * composite cursor and the routing of feed frames and personal notices.
 * Depends on no business module: it is the lower layer. Every piece of data it does not own comes
 * through a port declared in this package and implemented by the module that owns that data
 * ({@code auth} implements {@link com.livecomerce.realtime.StreamTicketPort}).
 */
@org.springframework.modulith.ApplicationModule(displayName = "Realtime")
package com.livecomerce.realtime;
