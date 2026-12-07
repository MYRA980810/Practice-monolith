package com.livecomerce.seller;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Provided by {@code seller}: makes a failed directory sync visible. The owners' listeners
 * ({@code auth}, {@code live}, {@code review}) run each {@link SellerDirectoryApi} call through
 * {@link #guard}, which on failure logs at ERROR with the seller id and the event type, increments
 * {@value #METRIC}{@code {column, event}} and rethrows, so the Modulith event publication stays
 * incomplete. Until the next event for that seller or the daily reconciliation, the row is stale;
 * the metric is what makes that visible.
 */
@Component
public class SellerDirectorySyncFailures {

    public static final String METRIC = "seller.directory.sync.failures";

    private static final Logger log = LoggerFactory.getLogger(SellerDirectorySyncFailures.class);

    private final MeterRegistry meterRegistry;

    public SellerDirectorySyncFailures(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    /**
     * @param column the owner's columns being synced: identity, live or rating
     * @param event  the event that triggered the sync; its simple class name tags the metric
     */
    public void guard(String column, Object event, UUID sellerId, Runnable sync) {
        try {
            sync.run();
        } catch (RuntimeException e) {
            var eventType = event.getClass().getSimpleName();
            log.error("Seller directory sync failed, row left stale: sellerId={} column={} event={}",
                    sellerId, column, eventType, e);
            Counter.builder(METRIC)
                    .description("Seller directory syncs that failed in an event listener")
                    .tag("column", column)
                    .tag("event", eventType)
                    .register(meterRegistry)
                    .increment();
            throw e;
        }
    }
}
