package com.livecomerce.review.infrastructure.seller;

import com.livecomerce.review.ReviewSubmittedEvent;
import com.livecomerce.seller.SellerDirectoryApi;
import com.livecomerce.seller.SellerDirectorySyncFailures;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SellerDirectoryRatingListenerTest {

    @Mock SellerDirectoryApi sellerDirectoryApi;
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private SellerDirectoryRatingListener listener;

    @BeforeEach
    void setUp() {
        listener = new SellerDirectoryRatingListener(sellerDirectoryApi, new SellerDirectorySyncFailures(meters));
    }

    @Test
    void aFailedSync_isCountedForTheEventType_andRethrownSoThePublicationStaysIncomplete() {
        var sellerId = UUID.randomUUID();
        var boom = new IllegalStateException("db down");
        when(sellerDirectoryApi.syncRating(sellerId)).thenThrow(boom);

        assertThatThrownBy(() -> listener.on(new ReviewSubmittedEvent(UUID.randomUUID(), sellerId, null,
                UUID.randomUUID()))).isSameAs(boom);

        assertThat(meters.get(SellerDirectorySyncFailures.METRIC)
                .tag("column", "rating").tag("event", "ReviewSubmittedEvent").counter().count()).isEqualTo(1);
    }

    @Test
    void reviewSubmitted_syncsTheReviewedSeller() {
        var sellerId = UUID.randomUUID();

        listener.on(new ReviewSubmittedEvent(UUID.randomUUID(), sellerId, null, UUID.randomUUID()));

        verify(sellerDirectoryApi).syncRating(sellerId);
    }
}
