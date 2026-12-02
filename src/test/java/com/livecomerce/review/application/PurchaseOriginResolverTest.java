package com.livecomerce.review.application;

import com.livecomerce.live.LoadLiveTitlesPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort.SaleOrigin;
import com.livecomerce.review.application.PurchaseOriginResolver.PurchaseOrigin;
import com.livecomerce.review.application.query.SalesChannel;
import com.livecomerce.review.domain.Review;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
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

    @InjectMocks PurchaseOriginResolver resolver;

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
    void resolve_emptyPage_queriesNothing() {
        assertThat(resolver.resolve(List.of())).isEmpty();
        verifyNoInteractions(saleOriginsPort, liveTitlesPort);
    }
}
