package com.livecomerce.live.infrastructure.scheduler;

import com.livecomerce.live.application.ExpireNoShowLiveService;
import com.livecomerce.live.application.ScheduledLiveNoShowPolicy;
import com.livecomerce.live.application.port.out.LoadLivePort;
import com.livecomerce.live.domain.Live;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NoShowLiveExpirationJobTest {

    private static final Instant CUTOFF = Instant.parse("2026-12-08T11:45:00Z");

    @Mock LoadLivePort              loadLivePort;
    @Mock ScheduledLiveNoShowPolicy noShowPolicy;
    @Mock ExpireNoShowLiveService   expireNoShowLiveService;
    @InjectMocks NoShowLiveExpirationJob sut;

    private static Live overdueLive() {
        return Live.create(UUID.randomUUID(), "Overdue", null, CUTOFF.minusSeconds(60), 60);
    }

    @Test
    void expireNoShows_loadsOverdueLivesWithPolicyCutoffAndBatchLimit() {
        when(noShowPolicy.cutoff()).thenReturn(CUTOFF);
        when(loadLivePort.loadOverdueScheduled(CUTOFF, 100)).thenReturn(List.of());

        sut.expireNoShows();

        verify(loadLivePort).loadOverdueScheduled(CUTOFF, 100);
    }

    @Test
    void expireNoShows_expiresEachOverdueLiveWithTheSameCutoff() {
        var live1 = overdueLive();
        var live2 = overdueLive();
        when(noShowPolicy.cutoff()).thenReturn(CUTOFF);
        when(loadLivePort.loadOverdueScheduled(eq(CUTOFF), anyInt())).thenReturn(List.of(live1, live2));

        sut.expireNoShows();

        verify(expireNoShowLiveService).expire(live1, CUTOFF);
        verify(expireNoShowLiveService).expire(live2, CUTOFF);
    }

    @Test
    void expireNoShows_oneLiveFails_stillExpiresTheOthers() {
        var live1 = overdueLive();
        var live2 = overdueLive();
        when(noShowPolicy.cutoff()).thenReturn(CUTOFF);
        when(loadLivePort.loadOverdueScheduled(eq(CUTOFF), anyInt())).thenReturn(List.of(live1, live2));
        doThrow(new RuntimeException("boom")).when(expireNoShowLiveService).expire(live1, CUTOFF);

        sut.expireNoShows();

        verify(expireNoShowLiveService).expire(live2, CUTOFF);
    }

    @Test
    void expireNoShows_noOverdueLives_doesNothing() {
        when(noShowPolicy.cutoff()).thenReturn(CUTOFF);
        when(loadLivePort.loadOverdueScheduled(eq(CUTOFF), anyInt())).thenReturn(List.of());

        sut.expireNoShows();

        verifyNoInteractions(expireNoShowLiveService);
    }
}
