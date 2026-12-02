package com.livecomerce.review.application;

import com.livecomerce.live.LoadLiveTitlesPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort.SaleOrigin;
import com.livecomerce.review.application.query.SalesChannel;
import com.livecomerce.review.domain.Review;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Where each review's order was bought, for a whole page at once: one order query, plus one live
 * query only when the page has LIVE purchases (never one lookup per review).
 */
@Component
@RequiredArgsConstructor
class PurchaseOriginResolver {

    /** @param liveTitle the live's title for LIVE purchases; null for STORE ones (or an unknown live) */
    record PurchaseOrigin(SalesChannel salesChannel, String liveTitle) {}

    private final LoadOrderSaleOriginsPort saleOriginsPort;
    private final LoadLiveTitlesPort liveTitlesPort;

    /** Keyed by order id; a review whose order is unknown is absent. */
    Map<UUID, PurchaseOrigin> resolve(Collection<Review> reviews) {
        if (reviews.isEmpty()) {
            return Map.of();
        }
        var orderIds = reviews.stream().map(Review::getOrderId).collect(Collectors.toSet());
        var saleOrigins = saleOriginsPort.loadSaleOrigins(orderIds);

        var liveIds = saleOrigins.values().stream()
                .map(SaleOrigin::liveId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        var titles = liveIds.isEmpty() ? Map.<UUID, String>of() : liveTitlesPort.loadTitles(liveIds);

        Map<UUID, PurchaseOrigin> origins = new HashMap<>();
        saleOrigins.forEach((orderId, origin) -> origins.put(orderId, switch (origin.channel()) {
            case LIVE  -> new PurchaseOrigin(SalesChannel.LIVE,
                    origin.liveId() == null ? null : titles.get(origin.liveId()));
            case STORE -> new PurchaseOrigin(SalesChannel.STORE, null);
        }));
        return origins;
    }
}
