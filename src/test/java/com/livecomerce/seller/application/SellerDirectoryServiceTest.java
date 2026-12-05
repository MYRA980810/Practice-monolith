package com.livecomerce.seller.application;

import com.livecomerce.seller.SellerDirectoryApi.IdentitySnapshot;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort;
import com.livecomerce.seller.application.port.out.SellerDirectoryPort.Identity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SellerDirectoryServiceTest {

    @Mock SellerDirectoryPort port;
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
    void syncLive_passesTheActiveLiveOrNull() {
        var liveId = UUID.randomUUID();

        service.syncLive(sellerId, liveId);
        service.syncLive(sellerId, null);

        verify(port).upsertLive(sellerId, liveId);
        verify(port).upsertLive(sellerId, null);
    }

    @Test
    void syncRating_passesTheAggregate() {
        service.syncRating(sellerId, new BigDecimal("4.5"), 12);

        verify(port).upsertRating(sellerId, new BigDecimal("4.5"), 12);
    }

    @Test
    void syncRating_withoutReviews_storesNoAverage() {
        service.syncRating(sellerId, new BigDecimal("3.0"), 0);

        verify(port).upsertRating(sellerId, null, 0);
    }
}
