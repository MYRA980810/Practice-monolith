package com.livecomerce.seller.application;

import com.livecomerce.seller.LoadSellerActiveLivePort;
import com.livecomerce.seller.LoadSellerRatingPort;
import com.livecomerce.seller.LoadSellerRatingPort.SellerRating;
import com.livecomerce.seller.LoadSellerDirectoryIdentityPort;
import com.livecomerce.seller.LoadSellerDirectoryIdentityPort.SellerDirectoryIdentity;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort.Identity;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort.SyncScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SellerDirectoryServiceTest {

    @Mock SellerDirectoryPort port;
    @Mock LoadSellerActiveLivePort activeLivePort;
    @Mock LoadSellerRatingPort ratingPort;
    @Mock LoadSellerDirectoryIdentityPort identityPort;
    @InjectMocks SellerDirectoryService service;

    private final UUID sellerId = UUID.randomUUID();

    @Test
    void syncIdentity_readsTheIdentityUnderTheSellersLock_thenStoresIt_withTheNormalizedSearchText() {
        var createdAt = OffsetDateTime.parse("2026-11-01T08:00:00Z");
        when(identityPort.loadIdentity(sellerId)).thenReturn(Optional.of(new SellerDirectoryIdentity(
                "MaríaStore", "http://a/b.png", "MaríaStore", "María", "Núñez", true, createdAt)));
        var expected = new Identity(sellerId, "MaríaStore", "http://a/b.png", "mariastore maria nunez", true, createdAt);
        when(port.upsertIdentity(expected)).thenReturn(true);

        assertThat(service.syncIdentity(sellerId)).isTrue();

        var order = inOrder(port, identityPort);
        order.verify(port).lockForSync(sellerId, SyncScope.IDENTITY);
        order.verify(identityPort).loadIdentity(sellerId);
        order.verify(port).upsertIdentity(expected);
    }

    @Test
    void syncIdentity_withoutAnyName_storesAnEmptySearchText() {
        when(identityPort.loadIdentity(sellerId)).thenReturn(Optional.of(
                new SellerDirectoryIdentity(null, null, null, null, null, false, null)));

        assertThat(service.syncIdentity(sellerId)).isFalse();

        verify(port).upsertIdentity(new Identity(sellerId, null, null, "", false, null));
    }

    @Test
    void syncIdentity_whenTheUserIsNoLongerASeller_onlyHidesAnExistingRow() {
        when(identityPort.loadIdentity(sellerId)).thenReturn(Optional.empty());
        when(port.markIneligible(sellerId)).thenReturn(true);

        assertThat(service.syncIdentity(sellerId)).isTrue();

        verify(port, never()).upsertIdentity(any());
    }

    @Test
    void syncLive_readsTheActiveLiveUnderTheSellersLock_thenStoresIt() {
        var liveId = UUID.randomUUID();
        when(activeLivePort.loadActiveLiveId(sellerId)).thenReturn(Optional.of(liveId));

        when(port.upsertLive(sellerId, liveId)).thenReturn(true);

        assertThat(service.syncLive(sellerId)).isTrue();

        var order = inOrder(port, activeLivePort);
        order.verify(port).lockForSync(sellerId, SyncScope.LIVE);
        order.verify(activeLivePort).loadActiveLiveId(sellerId);
        order.verify(port).upsertLive(sellerId, liveId);
    }

    @Test
    void syncLive_withoutAnActiveLive_clearsIt() {
        when(activeLivePort.loadActiveLiveId(sellerId)).thenReturn(Optional.empty());

        service.syncLive(sellerId);

        verify(port).upsertLive(sellerId, null);
    }

    @Test
    void syncRating_readsTheAggregateUnderTheSellersLock_thenStoresIt() {
        when(ratingPort.loadRating(sellerId)).thenReturn(Optional.of(new SellerRating(4.25, 12)));
        when(port.upsertRating(sellerId, new BigDecimal("4.25"), 12)).thenReturn(true);

        assertThat(service.syncRating(sellerId)).isTrue();

        var order = inOrder(port, ratingPort);
        order.verify(port).lockForSync(sellerId, SyncScope.RATING);
        order.verify(ratingPort).loadRating(sellerId);
        order.verify(port).upsertRating(sellerId, new BigDecimal("4.25"), 12);
    }

    @Test
    void syncRating_withoutReviews_storesNoAverageAndZeroCount() {
        when(ratingPort.loadRating(sellerId)).thenReturn(Optional.empty());

        service.syncRating(sellerId);

        verify(port).upsertRating(sellerId, null, 0);
    }
}
