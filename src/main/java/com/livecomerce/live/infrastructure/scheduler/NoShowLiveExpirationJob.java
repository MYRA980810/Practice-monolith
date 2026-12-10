package com.livecomerce.live.infrastructure.scheduler;

import com.livecomerce.live.application.ExpireNoShowLiveService;
import com.livecomerce.live.application.ScheduledLiveNoShowPolicy;
import com.livecomerce.live.application.port.out.LoadLivePort;
import com.livecomerce.live.domain.Live;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Cancels SCHEDULED lives whose seller never started them within the no-show grace window
 * ({@link ScheduledLiveNoShowPolicy}) as CANCELLED / NO_SHOW. Without it they would stay
 * SCHEDULED forever: already hidden from Upcoming, but never resolved for the seller or the
 * subscribed buyers. Processes at most {@link #BATCH_SIZE} lives per tick, oldest first; any
 * backlog drains on the following ticks.
 */
@Component
@RequiredArgsConstructor
class NoShowLiveExpirationJob {

    static final int BATCH_SIZE = 100;

    private static final Logger log = LoggerFactory.getLogger(NoShowLiveExpirationJob.class);

    private final LoadLivePort              loadLivePort;
    private final ScheduledLiveNoShowPolicy noShowPolicy;
    private final ExpireNoShowLiveService   expireNoShowLiveService;

    /**
     * Not itself {@code @Transactional} — each {@code expireNoShowLiveService} call carries its
     * own transaction, and each live must commit and notify independently: one live failing to
     * expire must not roll back or block the ones already processed in the same tick.
     */
    @Scheduled(fixedDelayString = "${live.scheduled.no-show-check-ms:60000}")
    void expireNoShows() {
        var cutoff = noShowPolicy.cutoff();
        List<Live> overdue;
        try {
            overdue = loadLivePort.loadOverdueScheduled(cutoff, BATCH_SIZE);
        } catch (Exception e) {
            log.warn("No-show expiration: failed to load overdue SCHEDULED lives before {}; retrying next tick",
                    cutoff, e);
            return;
        }

        if (overdue.isEmpty()) {
            return;
        }

        log.info("No-show expiration: {} SCHEDULED live(s) scheduled before {}, cancelling as NO_SHOW",
                overdue.size(), cutoff);

        for (var live : overdue) {
            try {
                if (expireNoShowLiveService.expire(live, cutoff)) {
                    log.info("Live {} cancelled as NO_SHOW (scheduledAt={})", live.getId(), live.getScheduledAt());
                } else {
                    log.info("Live {} was started or cancelled before it could be expired; skipped", live.getId());
                }
            } catch (Exception e) {
                log.warn("Failed to expire no-show live {}", live.getId(), e);
            }
        }
    }
}
