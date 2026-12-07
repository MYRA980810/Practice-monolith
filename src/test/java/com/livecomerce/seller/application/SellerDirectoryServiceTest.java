package com.livecomerce.seller.application;

import com.livecomerce.seller.LoadSellerActiveLivePort;
import com.livecomerce.seller.LoadSellerRatingPort;
import com.livecomerce.seller.LoadSellerRatingPort.SellerRating;
import com.livecomerce.seller.SellerDirectoryApi.IdentitySnapshot;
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

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SellerDirectoryServiceTest {

    @Mock SellerDirectoryPort port;
    @Mock LoadSellerActiveLivePort activeLivePort;
    @Mock LoadSellerRatingPort ratingPort;
    @InjectMocks SellerDirectoryService service;

    private final UUID sellerId = UUID.randomUUID();

    @Test
    void syncIdentity_storesTheSnapshot_withTheNormalizedSearchText() {
        var createdAt = OffsetDateTime.parse("2026-11-01T08:00:00Z");

        service.syncIdentity(new IdentitySnapshot(sellerId, "MaríaStore", "http://a/b.png",
                "MaríaStore", "María", "Núñez", true, createdAt));

        verify(port).upsertIdentity(new Identity(sellerId, "MaríaStore", "http://a/b.png",
                "mariastore maria nunez", true, createdAt));
    }

    @Test
    void syncIdentity_withoutAnyName_storesAnEmptySearchText() {
        service.syncIdentity(new IdentitySnapshot(sellerId, null, null, null, null, null, false, null));

        verify(port).upsertIdentity(new Identity(sellerId, null, null, "", false, null));
    }

    @Test
    void syncLive_readsTheActiveLiveUnderTheSellersLock_thenStoresIt() {
        var liveId = UUID.randomUUID();
        when(activeLivePort.loadActiveLiveId(sellerId)).thenReturn(Optional.of(liveId));

        service.syncLive(sellerId);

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

        service.syncRating(sellerId);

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
