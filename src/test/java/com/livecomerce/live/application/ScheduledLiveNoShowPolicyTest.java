package com.livecomerce.live.application;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScheduledLiveNoShowPolicyTest {

    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void cutoff_isNowMinusGracePeriod() {
        var policy = new ScheduledLiveNoShowPolicy(CLOCK, 15);

        assertThat(policy.cutoff()).isEqualTo(Instant.parse("2026-12-08T11:45:00Z"));
    }

    @Test
    void cutoff_withZeroGrace_isNow() {
        var policy = new ScheduledLiveNoShowPolicy(CLOCK, 0);

        assertThat(policy.cutoff()).isEqualTo(NOW);
    }

    @Test
    void cutoff_followsTheClock() {
        var later = Clock.offset(CLOCK, java.time.Duration.ofHours(1));
        var policy = new ScheduledLiveNoShowPolicy(later, 15);

        assertThat(policy.cutoff()).isEqualTo(Instant.parse("2026-12-08T12:45:00Z"));
    }

    @Test
    void rejectsNegativeGrace() {
        assertThatThrownBy(() -> new ScheduledLiveNoShowPolicy(CLOCK, -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no-show-grace-minutes");
    }
}
