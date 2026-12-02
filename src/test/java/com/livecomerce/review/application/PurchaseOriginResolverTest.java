package com.livecomerce.review.application;

import com.livecomerce.live.LoadLiveTitlesPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort.SaleOrigin;
import com.livecomerce.review.application.PurchaseOriginResolver.PurchaseOrigin;
import com.livecomerce.review.application.query.SalesChannel;
import com.livecomerce.review.domain.Review;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PurchaseOriginResolverTest {

    @Mock LoadOrderSaleOriginsPort saleOriginsPort;
    @Mock LoadLiveTitlesPort liveTitlesPort;

    SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

    PurchaseOriginResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new PurchaseOriginResolver(saleOriginsPort, liveTitlesPort, meterRegistry);
    }

    private static final UUID SELLER_ID = UUID.randomUUID();

    private static Review review(UUID orderId) {
        return Review.create(orderId, SELLER_ID, null, UUID.randomUUID(), 5, 5, 5, 5, null, false);
    }

    @Test
    void resolve_batchesOrdersAndLiveTitles_oneLookupEachForTheWholePage() {
        var liveOrderA = UUID.randomUUID();
        var liveOrderB = UUID.randomUUID();
        var storeOrder = UUID.randomUUID();
        var liveA = UUID.randomUUID();
        var liveB = UUID.randomUUID();
        when(saleOriginsPort.loadSaleOrigins(Set.of(liveOrderA, liveOrderB, storeOrder))).thenReturn(Map.of(
                liveOrderA, new SaleOrigin(SaleOrigin.Channel.LIVE, liveA),
                liveOrderB, new SaleOrigin(SaleOrigin.Channel.LIVE, liveB),
                storeOrder, new SaleOrigin(SaleOrigin.Channel.STORE, null)));
        when(liveTitlesPort.loadTitles(Set.of(liveA, liveB))).thenReturn(Map.of(liveA, "Spring drop", liveB, "Sale"));

        var origins = resolver.resolve(List.of(review(liveOrderA), review(liveOrderB), review(storeOrder)));

        assertThat(origins).containsExactlyInAnyOrderEntriesOf(Map.of(
                liveOrderA, new PurchaseOrigin(SalesChannel.LIVE, "Spring drop"),
                liveOrderB, new PurchaseOrigin(SalesChannel.LIVE, "Sale"),
                storeOrder, new PurchaseOrigin(SalesChannel.STORE, null)));
    }

    @Test
    void resolve_onlyStoreOrders_neverQueriesLives() {
        var storeOrder = UUID.randomUUID();
        when(saleOriginsPort.loadSaleOrigins(Set.of(storeOrder)))
                .thenReturn(Map.of(storeOrder, new SaleOrigin(SaleOrigin.Channel.STORE, null)));

        var origins = resolver.resolve(List.of(review(storeOrder)));

        assertThat(origins).containsEntry(storeOrder, new PurchaseOrigin(SalesChannel.STORE, null));
        verify(liveTitlesPort, never()).loadTitles(any());
    }

    @Test
    void resolve_liveWhoseTitleIsMissing_keepsTheChannelWithANullTitle() {
        var liveOrder = UUID.randomUUID();
        var liveId = UUID.randomUUID();
        when(saleOriginsPort.loadSaleOrigins(Set.of(liveOrder)))
                .thenReturn(Map.of(liveOrder, new SaleOrigin(SaleOrigin.Channel.LIVE, liveId)));
        when(liveTitlesPort.loadTitles(Set.of(liveId))).thenReturn(Map.of());

        var origins = resolver.resolve(List.of(review(liveOrder)));

        assertThat(origins).containsEntry(liveOrder, new PurchaseOrigin(SalesChannel.LIVE, null));
    }

    @Test
    void resolve_orderLookupFailure_degradesToNoOriginsAndNeverQueriesLives() {
        var liveOrder = UUID.randomUUID();
        when(saleOriginsPort.loadSaleOrigins(any())).thenThrow(new IllegalStateException("db down"));

        var origins = resolver.resolve(List.of(review(liveOrder)));

        assertThat(origins).isEmpty();
        verifyNoInteractions(liveTitlesPort);
        assertThat(degraded("salesChannel")).isEqualTo(1);
        assertThat(degraded("purchasedInLiveTitle")).isEqualTo(1);
    }

    @Test
    void resolve_liveLookupFailure_keepsTheChannelsWithNullTitles() {
        var liveOrder = UUID.randomUUID();
        var storeOrder = UUID.randomUUID();
        var liveId = UUID.randomUUID();
        when(saleOriginsPort.loadSaleOrigins(Set.of(liveOrder, storeOrder))).thenReturn(Map.of(
                liveOrder, new SaleOrigin(SaleOrigin.Channel.LIVE, liveId),
                storeOrder, new SaleOrigin(SaleOrigin.Channel.STORE, null)));
        when(liveTitlesPort.loadTitles(Set.of(liveId))).thenThrow(new IllegalStateException("db down"));

        var origins = resolver.resolve(List.of(review(liveOrder), review(storeOrder)));

        assertThat(origins).containsExactlyInAnyOrderEntriesOf(Map.of(
                liveOrder, new PurchaseOrigin(SalesChannel.LIVE, null),
                storeOrder, new PurchaseOrigin(SalesChannel.STORE, null)));
        assertThat(degraded("purchasedInLiveTitle")).isEqualTo(1);
        assertThat(degraded("salesChannel")).isZero();
    }

    @Test
    void resolve_success_countsNothingDegraded() {
        var storeOrder = UUID.randomUUID();
        when(saleOriginsPort.loadSaleOrigins(Set.of(storeOrder)))
                .thenReturn(Map.of(storeOrder, new SaleOrigin(SaleOrigin.Channel.STORE, null)));

        resolver.resolve(List.of(review(storeOrder)));

        assertThat(meterRegistry.find(PurchaseOriginResolver.DEGRADED_FIELD_METRIC).counters()).isEmpty();
    }

    private double degraded(String field) {
        var counter = meterRegistry.find(PurchaseOriginResolver.DEGRADED_FIELD_METRIC).tag("field", field).counter();
        return counter == null ? 0 : counter.count();
    }

    @Test
    void resolve_emptyPage_queriesNothing() {
        assertThat(resolver.resolve(List.of())).isEmpty();
        verifyNoInteractions(saleOriginsPort, liveTitlesPort);
    }
}
