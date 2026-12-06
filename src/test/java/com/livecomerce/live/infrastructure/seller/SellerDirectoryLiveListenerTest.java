package com.livecomerce.live.infrastructure.seller;

import com.livecomerce.live.LiveCancelledEvent;
import com.livecomerce.live.LiveEndedEvent;
import com.livecomerce.live.LiveReconnectingEvent;
import com.livecomerce.live.LiveRevivedEvent;
import com.livecomerce.live.LiveStartedEvent;
import com.livecomerce.seller.SellerDirectoryApi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Every transition only names the seller to refresh: the directory re-reads the active live itself. */
@ExtendWith(MockitoExtension.class)
class SellerDirectoryLiveListenerTest {

    @Mock SellerDirectoryApi sellerDirectoryApi;
    @InjectMocks SellerDirectoryLiveListener listener;

    private final UUID liveId   = UUID.randomUUID();
    private final UUID sellerId = UUID.randomUUID();
    private final Instant now   = Instant.now();

    @Test
    void liveStarted_syncsTheSeller() {
        listener.on(new LiveStartedEvent(liveId, sellerId, "Live", List.of(), now));

        verify(sellerDirectoryApi).syncLive(sellerId);
    }

    @Test
    void liveEnded_syncsTheSeller() {
        listener.on(new LiveEndedEvent(liveId, sellerId, now));

        verify(sellerDirectoryApi).syncLive(sellerId);
    }

    @Test
    void liveReconnecting_syncsTheSeller() {
        listener.on(new LiveReconnectingEvent(liveId, sellerId, "stream lost"));

        verify(sellerDirectoryApi).syncLive(sellerId);
    }

    @Test
    void liveRevived_syncsTheSeller() {
        listener.on(new LiveRevivedEvent(liveId, sellerId, now));

        verify(sellerDirectoryApi).syncLive(sellerId);
    }

    @Test
    void liveCancelledWhileLive_syncsTheSeller() {
        listener.on(new LiveCancelledEvent(liveId, sellerId, "Live", List.of(), true, now));

        verify(sellerDirectoryApi).syncLive(sellerId);
    }

    @Test
    void liveCancelledWhileScheduled_changesNothing() {
        // A SCHEDULED live was never the seller's active live.
        listener.on(new LiveCancelledEvent(liveId, sellerId, "Live", List.of(), false, now));

        verifyNoInteractions(sellerDirectoryApi);
    }
}
