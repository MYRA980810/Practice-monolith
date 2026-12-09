package com.livecomerce.live.application;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

import static java.time.temporal.ChronoUnit.MINUTES;

/**
 * Decides when a SCHEDULED live counts as a no-show: once its {@code scheduledAt} is more than
 * {@code live.scheduled.no-show-grace-minutes} in the past, it no longer belongs in Upcoming.
 */
@Component
public class ScheduledLiveNoShowPolicy {

    private final Clock clock;
    private final long graceMinutes;

    public ScheduledLiveNoShowPolicy(Clock clock,
                                     @Value("${live.scheduled.no-show-grace-minutes:15}") long graceMinutes) {
        if (graceMinutes < 0) {
            throw new IllegalArgumentException(
                    "live.scheduled.no-show-grace-minutes must be >= 0, was " + graceMinutes);
        }
        this.clock = clock;
        this.graceMinutes = graceMinutes;
    }

    /** Earliest {@code scheduledAt} still considered upcoming; anything before it is overdue. */
    public Instant cutoff() {
        return clock.instant().minus(graceMinutes, MINUTES);
    }
}
