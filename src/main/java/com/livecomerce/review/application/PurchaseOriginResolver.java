package com.livecomerce.review.application;

import com.livecomerce.live.LoadLiveTitlesPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort.SaleOrigin;
import com.livecomerce.review.application.query.SalesChannel;
import com.livecomerce.shared.ResourceFailures;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Where each review's order was bought, for a whole page at once: one order query, plus one live
 * query only when the page has LIVE purchases (never one lookup per review).
 * <p>
 * Optional data: a failing lookup never fails the review page. If the order lookup fails, no
 * origin is returned (salesChannel and purchasedInLiveTitle null); if only the live lookup fails,
 * the channels are kept with null titles. Each failure logs a WARN and increments
 * {@value #DEGRADED_FIELD_METRIC} once per affected field, tagged {@code field} and {@code reason}
 * ({@code resource} = database unavailable, {@code other} = any other failure), like the seller
 * profile's {@code seller.profile.field.degraded}.
 * <p>
 * Callers must invoke it with no transaction active (after the page's own transaction closed): a
 * lookup failing inside a shared transaction would mark it rollback-only and fail the degraded page
 * on commit, and nesting would hold two connections per request. Each lookup then runs in its own
 * short repository transaction.
 */
@Component
@RequiredArgsConstructor
class PurchaseOriginResolver {

    static final String DEGRADED_FIELD_METRIC = "review.origin.degraded";

    private static final Logger log = LoggerFactory.getLogger(PurchaseOriginResolver.class);

    /** @param liveTitle the live's title for LIVE purchases; null for STORE ones (or an unknown live) */
    record PurchaseOrigin(SalesChannel salesChannel, String liveTitle) {}

    private final LoadOrderSaleOriginsPort saleOriginsPort;
    private final LoadLiveTitlesPort liveTitlesPort;
    private final MeterRegistry meterRegistry;

    /** Keyed by order id; an order that is unknown (or could not be loaded) is absent. */
    Map<UUID, PurchaseOrigin> resolve(Collection<UUID> reviewedOrderIds) {
        if (reviewedOrderIds.isEmpty()) {
            return Map.of();
        }
        var orderIds = Set.copyOf(reviewedOrderIds);
        Map<UUID, SaleOrigin> saleOrigins;
        try {
            saleOrigins = saleOriginsPort.loadSaleOrigins(orderIds);
        } catch (RuntimeException e) {
            log.warn("Failed to load the sale origins of {} reviewed orders; returning salesChannel and "
                    + "purchasedInLiveTitle as null", orderIds.size(), e);
            countDegraded("salesChannel", e);
            countDegraded("purchasedInLiveTitle", e);
            return Map.of();
        }

        var liveIds = saleOrigins.values().stream()
                .map(SaleOrigin::liveId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        var titles = loadTitles(liveIds);

        Map<UUID, PurchaseOrigin> origins = new HashMap<>();
        saleOrigins.forEach((orderId, origin) -> origins.put(orderId, switch (origin.channel()) {
            case LIVE  -> new PurchaseOrigin(SalesChannel.LIVE,
                    origin.liveId() == null ? null : titles.get(origin.liveId()));
            case STORE -> new PurchaseOrigin(SalesChannel.STORE, null);
        }));
        return origins;
    }

    private Map<UUID, String> loadTitles(Set<UUID> liveIds) {
        if (liveIds.isEmpty()) {
            return Map.of();
        }
        try {
            return liveTitlesPort.loadTitles(liveIds);
        } catch (RuntimeException e) {
            log.warn("Failed to load the titles of {} lives; returning purchasedInLiveTitle as null",
                    liveIds.size(), e);
            countDegraded("purchasedInLiveTitle", e);
            return Map.of();
        }
    }

    private void countDegraded(String field, RuntimeException failure) {
        var reason = ResourceFailures.isResourceFailure(failure) ? "resource" : "other";
        meterRegistry.counter(DEGRADED_FIELD_METRIC, "field", field, "reason", reason).increment();
    }
}
