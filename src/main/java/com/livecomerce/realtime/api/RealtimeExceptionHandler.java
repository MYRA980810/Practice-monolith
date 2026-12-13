package com.livecomerce.realtime.api;

import com.livecomerce.realtime.StreamTicketStoreUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;

/** Error mapping of the {@code realtime} controllers (the {@code live} advice does not reach them). */
@SuppressWarnings("null") // URI.create() is never null; ProblemDetail.setType expects @NonNull
@RestControllerAdvice(basePackages = "com.livecomerce.realtime")
class RealtimeExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(RealtimeExceptionHandler.class);

    /**
     * The stream-ticket store is down: 503 with {@code Retry-After} and code
     * {@code TICKET_STORE_UNAVAILABLE}, so the client backs off instead of refreshing its session.
     */
    @ExceptionHandler(StreamTicketStoreUnavailableException.class)
    ResponseEntity<ProblemDetail> handleTicketStoreUnavailable(StreamTicketStoreUnavailableException e) {
        log.error("Stream ticket store unavailable ({}); answering 503 {}",
                e.getCause() != null ? e.getCause().getClass().getSimpleName() : e.getMessage(),
                StreamTicketStoreUnavailableException.CODE);
        var detail = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Stream tickets are temporarily unavailable. Retry after the Retry-After delay.");
        detail.setType(URI.create("https://livecomerce.com/errors/ticket-store-unavailable"));
        detail.setProperty("code", StreamTicketStoreUnavailableException.CODE);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER,
                        String.valueOf(StreamTicketStoreUnavailableException.RETRY_AFTER.toSeconds()))
                .body(detail);
    }
}
