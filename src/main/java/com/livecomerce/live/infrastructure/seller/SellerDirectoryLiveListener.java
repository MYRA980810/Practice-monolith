package com.livecomerce.live.infrastructure.seller;

import com.livecomerce.live.LiveCancelledEvent;
import com.livecomerce.live.LiveEndedEvent;
import com.livecomerce.live.LiveReconnectingEvent;
import com.livecomerce.live.LiveRevivedEvent;
import com.livecomerce.live.LiveStartedEvent;
import com.livecomerce.seller.SellerDirectoryApi;
import lombok.RequiredArgsConstructor;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Keeps the seller directory's live column current. The event only says which seller to refresh;
 * {@link SellerDirectoryApi#syncLive} re-reads the seller's active live itself (through {@code
 * SellerActiveLiveAdapter}), so delivery order and the event's payload do not matter. Failures
 * propagate so the Modulith event publication stays incomplete and can be resubmitted.
 */
@Component
@RequiredArgsConstructor
class SellerDirectoryLiveListener {

    private final SellerDirectoryApi sellerDirectoryApi;

    @ApplicationModuleListener
    void on(LiveStartedEvent event) {
        sellerDirectoryApi.syncLive(event.sellerId());
    }

    @ApplicationModuleListener
    void on(LiveEndedEvent event) {
        sellerDirectoryApi.syncLive(event.sellerId());
    }

    @ApplicationModuleListener
    void on(LiveReconnectingEvent event) {
        sellerDirectoryApi.syncLive(event.sellerId());
    }

    @ApplicationModuleListener
    void on(LiveRevivedEvent event) {
        sellerDirectoryApi.syncLive(event.sellerId());
    }

    @ApplicationModuleListener
    void on(LiveCancelledEvent event) {
        if (!event.wasLive()) {
            // Cancelled while SCHEDULED: it was never the seller's active live.
            return;
        }
        sellerDirectoryApi.syncLive(event.sellerId());
    }
}
