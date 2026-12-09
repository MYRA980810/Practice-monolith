package com.livecomerce.live.application;

import com.livecomerce.live.LiveCancelledEvent;
import com.livecomerce.live.application.port.out.LoadLiveSubscriptionPort;
import com.livecomerce.live.application.port.out.SaveLivePort;
import com.livecomerce.live.application.port.out.SaveLiveSubscriptionPort;
import com.livecomerce.live.domain.Live;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * System path (no seller check) that cancels a SCHEDULED live its seller never started within
 * the no-show grace window. The transition is a conditional update, so a seller starting or
 * cancelling the live concurrently wins and nothing is published. Never closes a room: a
 * SCHEDULED live has none open.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ExpireNoShowLiveService {

    private final SaveLivePort              saveLivePort;
    private final LoadLiveSubscriptionPort  loadLiveSubscriptionPort;
    private final SaveLiveSubscriptionPort  saveLiveSubscriptionPort;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock                     clock;

    /** @return {@code true} if the live was cancelled as a no-show by this call */
    public boolean expire(Live live, Instant cutoff) {
        var now = clock.instant();
        if (!saveLivePort.markNoShowIfStillScheduled(live.getId(), cutoff, now)) {
            return false;
        }

        var subscriberIds = loadLiveSubscriptionPort.loadSubscriberIdsByLiveId(live.getId());
        eventPublisher.publishEvent(new LiveCancelledEvent(
                live.getId(), live.getSellerId(), live.getTitle(),
                subscriberIds, false, now, true));
        saveLiveSubscriptionPort.deleteAllByLiveId(live.getId());
        return true;
    }
}
