package com.livecomerce.realtime.application;

import com.livecomerce.realtime.StreamTicketPort;
import com.livecomerce.realtime.StreamTicketStoreUnavailableException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IssueStreamTicketServiceTest {

    private final StreamTicketPort streamTicketPort = mock(StreamTicketPort.class);
    private final IssueStreamTicketService service = new IssueStreamTicketService(streamTicketPort);

    @Test
    void issue_returnsTheTicketBoundToTheUserWithItsLifetimeInMs() {
        var userId = UUID.randomUUID();
        when(streamTicketPort.issue(userId))
                .thenReturn(new StreamTicketPort.StreamTicket("opaque", Duration.ofSeconds(30)));

        var result = service.issue(userId);

        assertThat(result.ticket()).isEqualTo("opaque");
        assertThat(result.expiresInMs()).isEqualTo(30_000L);
    }

    @Test
    void issue_storeUnavailable_propagatesSoTheApiAnswers503() {
        var userId = UUID.randomUUID();
        when(streamTicketPort.issue(userId))
                .thenThrow(new StreamTicketStoreUnavailableException("down", new RuntimeException("redis")));

        assertThatThrownBy(() -> service.issue(userId)).isInstanceOf(StreamTicketStoreUnavailableException.class);
    }
}
