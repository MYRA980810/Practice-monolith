package com.livecomerce.live.infrastructure.seller;

import com.livecomerce.live.LiveCancelledEvent;
import com.livecomerce.live.LiveEndedEvent;
import com.livecomerce.live.LiveReconnectingEvent;
import com.livecomerce.live.LiveRevivedEvent;
import com.livecomerce.live.LiveStartedEvent;
import com.livecomerce.seller.SellerDirectoryApi;
import com.livecomerce.seller.SellerDirectorySyncFailures;
import lombok.RequiredArgsConstructor;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Keeps the seller directory's live column current. The event only says which seller to refresh;
 * {@link SellerDirectoryApi#syncLive} re-reads the seller's active live itself (through {@code
 * SellerActiveLiveAdapter}), so delivery order and the event's payload do not matter. Failures are
 * logged and counted ({@link SellerDirectorySyncFailures}) and propagate so the Modulith event
 * publication stays incomplete; the daily directory reconciliation heals the row.
 */
@Component
@RequiredArgsConstructor
class SellerDirectoryLiveListener {

    private final SellerDirectoryApi sellerDirectoryApi;
    private final SellerDirectorySyncFailures syncFailures;

    @ApplicationModuleListener
    void on(LiveStartedEvent event) {
        sync(event, event.sellerId());
    }

    @ApplicationModuleListener
    void on(LiveEndedEvent event) {
        sync(event, event.sellerId());
    }

    @ApplicationModuleListener
    void on(LiveReconnectingEvent event) {
        sync(event, event.sellerId());
    }

    @ApplicationModuleListener
    void on(LiveRevivedEvent event) {
        sync(event, event.sellerId());
    }

    @ApplicationModuleListener
    void on(LiveCancelledEvent event) {
        if (!event.wasLive()) {
            // Cancelled while SCHEDULED: it was never the seller's active live.
            return;
        }
        sync(event, event.sellerId());
    }

    private void sync(Object event, UUID sellerId) {
        syncFailures.guard("live", event, sellerId, () -> sellerDirectoryApi.syncLive(sellerId));
    }
}
