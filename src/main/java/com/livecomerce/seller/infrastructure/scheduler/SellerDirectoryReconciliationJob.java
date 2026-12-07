package com.livecomerce.seller.infrastructure.scheduler;

import com.livecomerce.seller.LoadSellerDirectoryIdentityPort;
import com.livecomerce.seller.SellerDirectoryApi;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Heals drift in the seller directory read-model: sellers deactivated by hand in the database
 * (there is no deactivation code path, so no event), and identity / live / rating changes whose
 * event publication failed or was lost. Walks every SELLER id from {@code auth} in keyset pages and
 * re-runs the three owners' syncs, the same path the event listeners use (re-read under the
 * seller's lock, absolute snapshot), so it can never write older data than a concurrent listener.
 *
 * <p>Not {@code @Transactional}: each sync commits on its own, and a failing seller or column is
 * logged and counted without stopping the run. Running on several instances at once is safe
 * (idempotent snapshots under per-seller locks), only redundant. Metrics:
 * {@code seller.directory.reconciliation.drift{column}} counts rows the run actually changed,
 * {@code seller.directory.reconciliation.failures{column}} counts failed syncs.
 */
@Component
class SellerDirectoryReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(SellerDirectoryReconciliationJob.class);

    private static final UUID FIRST_ID = new UUID(0L, 0L);
    static final String DRIFT_METRIC = "seller.directory.reconciliation.drift";
    static final String FAILURE_METRIC = "seller.directory.reconciliation.failures";

    record Summary(int sellers, int changedRows, int failures) {}

    private record Column(String name, Predicate<UUID> sync, Counter drift, Counter failures) {}

    private final LoadSellerDirectoryIdentityPort identityPort;
    private final int batchSize;
    private final List<Column> columns;

    SellerDirectoryReconciliationJob(SellerDirectoryApi directory, LoadSellerDirectoryIdentityPort identityPort,
                                     MeterRegistry meterRegistry,
                                     @Value("${seller.directory.reconciliation.batch-size:500}") int batchSize) {
        this.identityPort = identityPort;
        this.batchSize = Math.max(1, batchSize);
        this.columns = List.of(
                column("identity", directory::syncIdentity, meterRegistry),
                column("live", directory::syncLive, meterRegistry),
                column("rating", directory::syncRating, meterRegistry));
    }

    /** Daily by default; set the cron to "-" to disable it. */
    @Scheduled(cron = "${seller.directory.reconciliation.cron:0 30 4 * * *}",
               zone = "${seller.directory.reconciliation.zone:UTC}")
    void scheduledRun() {
        reconcile();
    }

    Summary reconcile() {
        long started = System.nanoTime();
        int sellers = 0;
        int failures = 0;
        var changedPerColumn = new int[columns.size()];
        var cursor = FIRST_ID;
        try {
            List<UUID> page;
            do {
                page = identityPort.listSellerIds(cursor, batchSize);
                for (var sellerId : page) {
                    sellers++;
                    for (int i = 0; i < columns.size(); i++) {
                        var column = columns.get(i);
                        try {
                            if (column.sync().test(sellerId)) {
                                changedPerColumn[i]++;
                                column.drift().increment();
                            }
                        } catch (RuntimeException e) {
                            failures++;
                            column.failures().increment();
                            log.error("Seller directory reconciliation failed: sellerId={} column={}",
                                    sellerId, column.name(), e);
                        }
                    }
                }
                if (!page.isEmpty()) {
                    cursor = page.getLast();
                }
            } while (page.size() == batchSize);
        } catch (RuntimeException e) {
            log.error("Seller directory reconciliation aborted while listing sellers after {} seller(s), cursor={}",
                    sellers, cursor, e);
        }
        long tookMs = (System.nanoTime() - started) / 1_000_000;
        int changed = Arrays.stream(changedPerColumn).sum();
        log.info("Seller directory reconciliation finished: sellers={} changedRows={} (identity={} live={} rating={}) "
                        + "failures={} tookMs={}",
                sellers, changed, changedPerColumn[0], changedPerColumn[1], changedPerColumn[2], failures, tookMs);
        return new Summary(sellers, changed, failures);
    }

    private static Column column(String name, Predicate<UUID> sync, MeterRegistry meters) {
        return new Column(name, sync,
                Counter.builder(DRIFT_METRIC).tag("column", name)
                        .description("Seller directory rows changed by the reconciliation").register(meters),
                Counter.builder(FAILURE_METRIC).tag("column", name)
                        .description("Seller directory syncs that failed during the reconciliation").register(meters));
    }
}
