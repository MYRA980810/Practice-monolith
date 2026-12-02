package com.livecomerce.review.application;

import com.livecomerce.live.LoadLiveTitlesPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort.SaleOrigin;
import com.livecomerce.review.application.query.SalesChannel;
import com.livecomerce.review.domain.Review;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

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
 * {@value #DEGRADED_FIELD_METRIC} once per affected field, tagged {@code field} (same style as the
 * seller profile's {@code seller.profile.field.degraded}).
 * <p>
 * Runs outside the caller's (read-only) transaction ({@code NOT_SUPPORTED}): a lookup failing inside
 * it would mark that shared transaction rollback-only, and the degraded page would then fail on
 * commit with {@code UnexpectedRollbackException}. Each lookup gets its own repository transaction.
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

    /** Keyed by order id; a review whose order is unknown (or could not be loaded) is absent. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    Map<UUID, PurchaseOrigin> resolve(Collection<Review> reviews) {
        if (reviews.isEmpty()) {
            return Map.of();
        }
        var orderIds = reviews.stream().map(Review::getOrderId).collect(Collectors.toSet());
        Map<UUID, SaleOrigin> saleOrigins;
        try {
            saleOrigins = saleOriginsPort.loadSaleOrigins(orderIds);
        } catch (RuntimeException e) {
            log.warn("Failed to load the sale origins of {} reviewed orders; returning salesChannel and "
                    + "purchasedInLiveTitle as null", orderIds.size(), e);
            countDegraded("salesChannel");
            countDegraded("purchasedInLiveTitle");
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
            countDegraded("purchasedInLiveTitle");
            return Map.of();
        }
    }

    private void countDegraded(String field) {
        meterRegistry.counter(DEGRADED_FIELD_METRIC, "field", field).increment();
    }
}
