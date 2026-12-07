package com.livecomerce.seller;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SellerDirectorySyncFailuresTest {

    record SomethingHappened(UUID sellerId) {}

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final SellerDirectorySyncFailures failures = new SellerDirectorySyncFailures(meters);
    private final UUID sellerId = UUID.randomUUID();

    @Test
    void guard_runsTheSync_andCountsNothingWhenItSucceeds() {
        var ran = new AtomicBoolean();

        failures.guard("live", new SomethingHappened(sellerId), sellerId, () -> ran.set(true));

        assertThat(ran).isTrue();
        assertThat(meters.find(SellerDirectorySyncFailures.METRIC).counters()).isEmpty();
    }

    @Test
    void guard_countsTheFailureByColumnAndEventType_thenRethrowsTheSameException() {
        var boom = new IllegalStateException("db down");

        assertThatThrownBy(() -> failures.guard("rating", new SomethingHappened(sellerId), sellerId, () -> {
            throw boom;
        })).isSameAs(boom);

        assertThat(meters.get(SellerDirectorySyncFailures.METRIC)
                .tag("column", "rating").tag("event", "SomethingHappened").counter().count()).isEqualTo(1);
    }
}
