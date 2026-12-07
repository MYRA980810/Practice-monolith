package com.livecomerce.seller.infrastructure.scheduler;

import com.livecomerce.seller.LoadSellerDirectoryIdentityPort;
import com.livecomerce.seller.SellerDirectoryApi;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SellerDirectoryReconciliationJobTest {

    private static final UUID START = new UUID(0L, 0L);

    // Lenient: a strict-stubs mismatch would throw inside the job and be counted as a sync failure.
    @Mock(strictness = Mock.Strictness.LENIENT) SellerDirectoryApi directory;
    @Mock LoadSellerDirectoryIdentityPort identityPort;

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private SellerDirectoryReconciliationJob job;

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        job = new SellerDirectoryReconciliationJob(directory, identityPort, meters, 2);
    }

    @Test
    void reconcile_walksEverySellerInKeysetPages_andResyncsEachOwnersColumns() {
        when(identityPort.listSellerIds(START, 2)).thenReturn(List.of(a, b));
        when(identityPort.listSellerIds(b, 2)).thenReturn(List.of(c));

        var summary = job.reconcile();

        assertThat(summary.sellers()).isEqualTo(3);
        for (var seller : List.of(a, b, c)) {
            var order = inOrder(directory);
            order.verify(directory).syncIdentity(seller);
            order.verify(directory).syncLive(seller);
            order.verify(directory).syncRating(seller);
        }
    }

    @Test
    void reconcile_countsOnlyTheRowsThatActuallyChanged_perColumn() {
        when(identityPort.listSellerIds(START, 2)).thenReturn(List.of(a, b));
        when(identityPort.listSellerIds(b, 2)).thenReturn(List.of());
        when(directory.syncIdentity(a)).thenReturn(true);    // deactivated by hand in the database
        when(directory.syncLive(b)).thenReturn(true);        // a lost live publication
        when(directory.syncRating(b)).thenReturn(true);

        var summary = job.reconcile();

        assertThat(drift("identity")).isEqualTo(1);
        assertThat(drift("live")).isEqualTo(1);
        assertThat(drift("rating")).isEqualTo(1);
        assertThat(summary.changedRows()).isEqualTo(3);
        assertThat(summary.failures()).isZero();
    }

    @Test
    void reconcile_aFailingSync_isCountedAndDoesNotStopTheOtherColumnsOrSellers() {
        when(identityPort.listSellerIds(START, 2)).thenReturn(List.of(a, b));
        when(identityPort.listSellerIds(b, 2)).thenReturn(List.of());
        when(directory.syncIdentity(a)).thenThrow(new IllegalStateException("boom"));
        when(directory.syncRating(b)).thenReturn(true);

        var summary = job.reconcile();

        verify(directory).syncLive(a);
        verify(directory).syncRating(a);
        verify(directory).syncIdentity(b);
        assertThat(summary.failures()).isEqualTo(1);
        assertThat(meters.get("seller.directory.reconciliation.failures").tag("column", "identity")
                .counter().count()).isEqualTo(1);
        assertThat(drift("rating")).isEqualTo(1);
    }

    @Test
    void reconcile_whenListingSellersFails_stopsTheRunWithoutThrowing() {
        when(identityPort.listSellerIds(START, 2)).thenReturn(List.of(a, b));
        when(identityPort.listSellerIds(b, 2)).thenThrow(new IllegalStateException("db down"));

        assertThatCode(() -> assertThat(job.reconcile().sellers()).isEqualTo(2)).doesNotThrowAnyException();
    }

    @Test
    void reconcile_withoutSellers_syncsNothing() {
        when(identityPort.listSellerIds(START, 2)).thenReturn(List.of());

        assertThat(job.reconcile().sellers()).isZero();
        verifyNoInteractions(directory);
    }

    private double drift(String column) {
        var counter = meters.find("seller.directory.reconciliation.drift").tag("column", column).counter();
        return counter == null ? 0 : counter.count();
    }
}
