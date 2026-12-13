package com.livecomerce.realtime.api;

import com.livecomerce.realtime.application.port.in.IssueStreamTicketUseCase;
import com.livecomerce.shared.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Called server-to-server by the Next.js app (with the Bearer token) right before the browser opens
 * {@code GET /api/stream} with {@code X-Stream-Ticket}. BUYER and SELLER, like the stream itself.
 * The ticket is a credential: never cached.
 */
@RestController
@RequiredArgsConstructor
class StreamTicketController {

    private final IssueStreamTicketUseCase issueStreamTicketUseCase;

    @PreAuthorize("hasAnyRole('BUYER','SELLER')")
    @PostMapping("/api/stream/ticket")
    ResponseEntity<StreamTicketResponse> issue(@AuthenticationPrincipal UserPrincipal principal) {
        var ticket = issueStreamTicketUseCase.issue(principal.getUserId());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new StreamTicketResponse(ticket.ticket(), ticket.expiresInMs()));
    }
}
