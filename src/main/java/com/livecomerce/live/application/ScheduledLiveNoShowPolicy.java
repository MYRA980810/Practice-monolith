package com.livecomerce.live.application;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

import static java.time.temporal.ChronoUnit.HOURS;
import static java.time.temporal.ChronoUnit.MINUTES;

/**
 * Decides when a SCHEDULED live counts as a no-show: once its {@code scheduledAt} is more than
 * {@code live.scheduled.no-show-grace-minutes} in the past, it no longer belongs in Upcoming.
 * A no-show whose {@code scheduledAt} is more than {@code live.scheduled.no-show-silent-after-hours}
 * in the past is stale: it is still expired, but nobody is notified about it.
 */
@Component
public class ScheduledLiveNoShowPolicy {

    private final Clock clock;
    private final long graceMinutes;
    private final long silentAfterHours;

    public ScheduledLiveNoShowPolicy(Clock clock,
                                     @Value("${live.scheduled.no-show-grace-minutes:15}") long graceMinutes,
                                     @Value("${live.scheduled.no-show-silent-after-hours:24}") long silentAfterHours) {
        if (graceMinutes < 0) {
            throw new IllegalArgumentException(
                    "live.scheduled.no-show-grace-minutes must be >= 0, was " + graceMinutes);
        }
        if (silentAfterHours <= 0) {
            throw new IllegalArgumentException(
                    "live.scheduled.no-show-silent-after-hours must be > 0, was " + silentAfterHours);
        }
        this.clock = clock;
        this.graceMinutes = graceMinutes;
        this.silentAfterHours = silentAfterHours;
    }

    /** Earliest {@code scheduledAt} still considered upcoming; anything before it is overdue. */
    public Instant cutoff() {
        return clock.instant().minus(graceMinutes, MINUTES);
    }

    /**
     * Whether a no-show scheduled at {@code scheduledAt} is too old to be worth notifying about
     * (e.g. the backlog of long-forgotten lives expired on first deploy). Strictly older than
     * {@code silentAfterHours}: a live exactly that old is not stale.
     */
    public boolean isStale(Instant scheduledAt) {
        return scheduledAt.isBefore(clock.instant().minus(silentAfterHours, HOURS));
    }
}
