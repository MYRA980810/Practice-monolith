package com.livecomerce.realtime.api;

/** Single-use ticket for {@code X-Stream-Ticket}, valid for {@code expiresInMs} from issuance. */
record StreamTicketResponse(String ticket, long expiresInMs) {}
