package com.livecomerce.review.application;

import com.livecomerce.live.LoadLiveTitlesPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort.SaleOrigin;
import com.livecomerce.review.application.PurchaseOriginResolver.PurchaseOrigin;
import com.livecomerce.review.application.query.SalesChannel;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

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

        var origins = resolver.resolve(List.of(liveOrderA, liveOrderB, storeOrder));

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

        var origins = resolver.resolve(List.of(storeOrder));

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

        var origins = resolver.resolve(List.of(liveOrder));

        assertThat(origins).containsEntry(liveOrder, new PurchaseOrigin(SalesChannel.LIVE, null));
    }

    @Test
    void resolve_orderLookupFailure_degradesToNoOriginsAndNeverQueriesLives() {
        when(saleOriginsPort.loadSaleOrigins(any())).thenThrow(new IllegalStateException("boom"));

        var origins = resolver.resolve(List.of(UUID.randomUUID()));

        assertThat(origins).isEmpty();
        verifyNoInteractions(liveTitlesPort);
        assertThat(degraded("salesChannel", "other")).isEqualTo(1);
        assertThat(degraded("purchasedInLiveTitle", "other")).isEqualTo(1);
    }

    @Test
    void resolve_orderLookupDatabaseOutage_isTaggedAsAResourceFailure() {
        when(saleOriginsPort.loadSaleOrigins(any()))
                .thenThrow(new DataAccessResourceFailureException("Unable to acquire JDBC Connection"));

        resolver.resolve(List.of(UUID.randomUUID()));

        assertThat(degraded("salesChannel", "resource")).isEqualTo(1);
        assertThat(degraded("purchasedInLiveTitle", "resource")).isEqualTo(1);
        assertThat(degraded("salesChannel", "other")).isZero();
    }

    @Test
    void resolve_liveLookupFailure_keepsTheChannelsWithNullTitles() {
        var liveOrder = UUID.randomUUID();
        var storeOrder = UUID.randomUUID();
        var liveId = UUID.randomUUID();
        when(saleOriginsPort.loadSaleOrigins(Set.of(liveOrder, storeOrder))).thenReturn(Map.of(
                liveOrder, new SaleOrigin(SaleOrigin.Channel.LIVE, liveId),
                storeOrder, new SaleOrigin(SaleOrigin.Channel.STORE, null)));
        when(liveTitlesPort.loadTitles(Set.of(liveId)))
                .thenThrow(new DataAccessResourceFailureException("Unable to acquire JDBC Connection"));

        var origins = resolver.resolve(List.of(liveOrder, storeOrder));

        assertThat(origins).containsExactlyInAnyOrderEntriesOf(Map.of(
                liveOrder, new PurchaseOrigin(SalesChannel.LIVE, null),
                storeOrder, new PurchaseOrigin(SalesChannel.STORE, null)));
        assertThat(degraded("purchasedInLiveTitle", "resource")).isEqualTo(1);
        assertThat(meterRegistry.find(PurchaseOriginResolver.DEGRADED_FIELD_METRIC).tag("field", "salesChannel")
                .counter()).isNull();
    }

    @Test
    void resolve_success_countsNothingDegraded() {
        var storeOrder = UUID.randomUUID();
        when(saleOriginsPort.loadSaleOrigins(Set.of(storeOrder)))
                .thenReturn(Map.of(storeOrder, new SaleOrigin(SaleOrigin.Channel.STORE, null)));

        resolver.resolve(List.of(storeOrder));

        assertThat(meterRegistry.find(PurchaseOriginResolver.DEGRADED_FIELD_METRIC).counters()).isEmpty();
    }

    @Test
    void resolve_emptyPage_queriesNothing() {
        assertThat(resolver.resolve(List.of())).isEmpty();
        verifyNoInteractions(saleOriginsPort, liveTitlesPort);
    }

    private double degraded(String field, String reason) {
        var counter = meterRegistry.find(PurchaseOriginResolver.DEGRADED_FIELD_METRIC)
                .tag("field", field).tag("reason", reason).counter();
        return counter == null ? 0 : counter.count();
    }
}
