package com.livecomerce.realtime.application;

import com.livecomerce.realtime.StreamTicketPort;
import com.livecomerce.realtime.application.port.in.IssueStreamTicketUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * The browser can't send the Bearer token (it lives in an httpOnly cookie of the Next.js app), so
 * the Next.js server trades it for a short-lived, single-use ticket that the browser presents in
 * {@code X-Stream-Ticket} when it opens {@code GET /api/stream}. A new ticket per connection and
 * per reconnection. A {@link com.livecomerce.realtime.StreamTicketStoreUnavailableException}
 * propagates so the API answers 503.
 */
@Service
@RequiredArgsConstructor
class IssueStreamTicketService implements IssueStreamTicketUseCase {

    private final StreamTicketPort streamTicketPort;

    @Override
    public IssuedStreamTicket issue(UUID userId) {
        var ticket = streamTicketPort.issue(userId);
        return new IssuedStreamTicket(ticket.value(), ticket.ttl().toMillis());
    }
}
