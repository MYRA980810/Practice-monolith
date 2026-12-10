package com.livecomerce.live.api;

import com.livecomerce.live.domain.Live;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class LiveResponseTest {

    @Test
    void from_notCancelled_hasNullCancellationReason() {
        var live = Live.create(UUID.randomUUID(), "My Live", null, null, 60);

        assertThat(LiveResponse.from(live).cancellationReason()).isNull();
    }

    @Test
    void from_cancelledBySeller_exposesSellerCancellationReason() {
        var live = Live.create(UUID.randomUUID(), "My Live", null, null, 60);
        live.cancel();

        assertThat(LiveResponse.from(live).cancellationReason()).isEqualTo("SELLER");
    }
}
