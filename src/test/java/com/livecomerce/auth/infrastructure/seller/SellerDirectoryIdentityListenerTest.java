package com.livecomerce.auth.infrastructure.seller;

import com.livecomerce.auth.domain.SellerIdentityChangedEvent;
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

/** The event only names the seller: the directory re-reads the identity itself. */
@ExtendWith(MockitoExtension.class)
class SellerDirectoryIdentityListenerTest {

    @Mock SellerDirectoryApi sellerDirectoryApi;
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private SellerDirectoryIdentityListener listener;

    @BeforeEach
    void setUp() {
        listener = new SellerDirectoryIdentityListener(sellerDirectoryApi, new SellerDirectorySyncFailures(meters));
    }

    @Test
    void aFailedSync_isCountedForTheEventType_andRethrownSoThePublicationStaysIncomplete() {
        var sellerId = UUID.randomUUID();
        var boom = new IllegalStateException("db down");
        when(sellerDirectoryApi.syncIdentity(sellerId)).thenThrow(boom);

        assertThatThrownBy(() -> listener.on(new SellerIdentityChangedEvent(sellerId))).isSameAs(boom);

        assertThat(meters.get(SellerDirectorySyncFailures.METRIC)
                .tag("column", "identity").tag("event", "SellerIdentityChangedEvent").counter().count())
                .isEqualTo(1);
    }

    @Test
    void identityChanged_syncsTheSeller() {
        var sellerId = UUID.randomUUID();

        listener.on(new SellerIdentityChangedEvent(sellerId));

        verify(sellerDirectoryApi).syncIdentity(sellerId);
    }
}
