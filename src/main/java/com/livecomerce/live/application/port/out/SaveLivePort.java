package com.livecomerce.live.application.port.out;

import com.livecomerce.live.domain.Live;

import java.time.Instant;
import java.util.UUID;

public interface SaveLivePort {

    Live save(Live live);

    /**
     * Atomically cancels the live as a NO_SHOW, stamping {@code now} as its {@code updatedAt},
     * but only if it is still SCHEDULED with {@code scheduledAt} before {@code cutoff}. A live the
     * seller started or cancelled in the meantime is left untouched.
     *
     * @return {@code true} if this call performed the transition
     */
    boolean markNoShowIfStillScheduled(UUID liveId, Instant cutoff, Instant now);
}
