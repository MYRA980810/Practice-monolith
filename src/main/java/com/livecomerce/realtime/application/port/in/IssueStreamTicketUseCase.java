package com.livecomerce.realtime.application.port.in;

import java.util.UUID;

/** Issues the single-use ticket that opens {@code GET /api/stream} without a Bearer header. */
public interface IssueStreamTicketUseCase {

    IssuedStreamTicket issue(UUID userId);

    record IssuedStreamTicket(String ticket, long expiresInMs) {}
}
