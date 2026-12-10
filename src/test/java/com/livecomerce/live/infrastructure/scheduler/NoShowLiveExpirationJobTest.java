package com.livecomerce.live.infrastructure.scheduler;

import com.livecomerce.live.application.ExpireNoShowLiveService;
import com.livecomerce.live.application.ScheduledLiveNoShowPolicy;
import com.livecomerce.live.application.port.out.LoadLivePort;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.livecomerce.live.domain.Live;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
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

    private final Logger jobLogger = (Logger) LoggerFactory.getLogger(NoShowLiveExpirationJob.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    @BeforeEach
    void captureLogs() {
        logs.start();
        jobLogger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        jobLogger.detachAppender(logs);
    }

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

    @Test
    void expireNoShows_oneLiveFails_logsTheFailureWithItsCause() {
        var live = overdueLive();
        var failure = new IllegalStateException("boom");
        when(noShowPolicy.cutoff()).thenReturn(CUTOFF);
        when(loadLivePort.loadOverdueScheduled(eq(CUTOFF), anyInt())).thenReturn(List.of(live));
        doThrow(failure).when(expireNoShowLiveService).expire(live, CUTOFF);

        sut.expireNoShows();

        assertThat(logs.list)
                .filteredOn(e -> e.getLevel() == Level.WARN)
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.getFormattedMessage()).contains(live.getId().toString());
                    assertThat(e.getThrowableProxy()).isNotNull();
                    assertThat(e.getThrowableProxy().getMessage()).isEqualTo("boom");
                });
    }

    @Test
    void expireNoShows_loadFails_logsWarningWithCauseAndDoesNotThrow() {
        when(noShowPolicy.cutoff()).thenReturn(CUTOFF);
        when(loadLivePort.loadOverdueScheduled(eq(CUTOFF), anyInt()))
                .thenThrow(new IllegalStateException("db down"));

        assertThatCode(sut::expireNoShows).doesNotThrowAnyException();

        verifyNoInteractions(expireNoShowLiveService);
        assertThat(logs.list)
                .filteredOn(e -> e.getLevel() == Level.WARN)
                .singleElement()
                .satisfies(e -> assertThat(e.getThrowableProxy().getMessage()).isEqualTo("db down"));
    }
}
