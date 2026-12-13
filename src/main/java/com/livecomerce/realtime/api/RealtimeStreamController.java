package com.livecomerce.realtime.api;

import com.livecomerce.realtime.api.RealtimeConnectionRegistry.StreamRole;
import com.livecomerce.shared.UserPrincipal;
import jakarta.annotation.Nullable;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * The unified per-user SSE stream (contract WU4, section 3): BUYER gets the active-lives feed and
 * SELLER does not; both get {@code ready} and the heartbeat. Opened with {@code X-Stream-Ticket}
 * (web) or a Bearer token (mobile). The role check runs before the emitter is registered, so any
 * other role gets a plain 403 ProblemDetail instead of a stream. On reconnect the client sends the
 * composite cursor in {@code Last-Event-ID} — see {@link RealtimeConnectionRegistry#connect}. A user
 * over the per-instance connection cap gets 429.
 */
@RestController
@RequiredArgsConstructor
class RealtimeStreamController {

    /** Tells nginx-style proxies not to buffer the stream. */
    static final String ACCEL_BUFFERING_HEADER = "X-Accel-Buffering";

    private final RealtimeConnectionRegistry registry;

    @PreAuthorize("hasAnyRole('BUYER','SELLER')")
    @GetMapping(path = "/api/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<SseEmitter> stream(
            @AuthenticationPrincipal UserPrincipal principal,
            @Nullable @RequestHeader(name = "Last-Event-ID", required = false) String lastEventId) {

        return registry.connect(principal.getUserId(), roleOf(principal), lastEventId)
                .map(emitter -> ResponseEntity.ok()
                        .cacheControl(CacheControl.noCache().noTransform())
                        .header(ACCEL_BUFFERING_HEADER, "no")
                        .body(emitter))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build());
    }

    /** A user holds exactly one role; {@code @PreAuthorize} already guarantees it is BUYER or SELLER. */
    private static StreamRole roleOf(UserPrincipal principal) {
        return principal.getAuthorities().stream().anyMatch(a -> "ROLE_BUYER".equals(a.getAuthority()))
                ? StreamRole.BUYER
                : StreamRole.SELLER;
    }
}
