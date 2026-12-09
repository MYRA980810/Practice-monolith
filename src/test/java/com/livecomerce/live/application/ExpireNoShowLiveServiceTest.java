package com.livecomerce.live.application;

import com.livecomerce.live.LiveCancelledEvent;
import com.livecomerce.live.application.port.out.LoadLiveSubscriptionPort;
import com.livecomerce.live.application.port.out.SaveLivePort;
import com.livecomerce.live.application.port.out.SaveLiveSubscriptionPort;
import com.livecomerce.live.domain.Live;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExpireNoShowLiveServiceTest {

    private static final Instant NOW    = Instant.parse("2026-12-08T12:00:00Z");
    private static final Instant CUTOFF = NOW.minusSeconds(15 * 60);
    private static final UUID SELLER_ID = UUID.randomUUID();

    @Mock SaveLivePort              saveLivePort;
    @Mock LoadLiveSubscriptionPort  loadLiveSubscriptionPort;
    @Mock SaveLiveSubscriptionPort  saveLiveSubscriptionPort;
    @Mock ApplicationEventPublisher eventPublisher;
    @Mock ScheduledLiveNoShowPolicy noShowPolicy;

    private ExpireNoShowLiveService sut;
    private Live live;

    @BeforeEach
    void setUp() {
        sut = new ExpireNoShowLiveService(saveLivePort, loadLiveSubscriptionPort, saveLiveSubscriptionPort,
                eventPublisher, noShowPolicy, Clock.fixed(NOW, ZoneOffset.UTC));
        live = Live.create(SELLER_ID, "Morning Show", null, CUTOFF.minusSeconds(60), 60);
    }

    @Test
    void expire_whenLiveNoLongerOverdueScheduled_publishesNothingAndKeepsSubscriptions() {
        when(saveLivePort.markNoShowIfStillScheduled(live.getId(), CUTOFF, NOW)).thenReturn(false);

        var expired = sut.expire(live, CUTOFF);

        assertThat(expired).isFalse();
        verifyNoInteractions(eventPublisher, loadLiveSubscriptionPort, saveLiveSubscriptionPort);
    }

    @Test
    void expire_staleLive_cancelsSilently_deletesSubscriptionsWithoutPublishing() {
        when(saveLivePort.markNoShowIfStillScheduled(live.getId(), CUTOFF, NOW)).thenReturn(true);
        when(noShowPolicy.isStale(live.getScheduledAt())).thenReturn(true);

        var expired = sut.expire(live, CUTOFF);

        assertThat(expired).isTrue();
        verify(saveLiveSubscriptionPort).deleteAllByLiveId(live.getId());
        verifyNoInteractions(eventPublisher, loadLiveSubscriptionPort);
    }

    @Test
    void expire_whenTransitioned_publishesNoShowCancellationAndDeletesSubscriptions() {
        var subscriber1 = UUID.randomUUID();
        var subscriber2 = UUID.randomUUID();
        when(saveLivePort.markNoShowIfStillScheduled(live.getId(), CUTOFF, NOW)).thenReturn(true);
        when(noShowPolicy.isStale(live.getScheduledAt())).thenReturn(false);
        when(loadLiveSubscriptionPort.loadSubscriberIdsByLiveId(live.getId()))
                .thenReturn(List.of(subscriber1, subscriber2));

        var expired = sut.expire(live, CUTOFF);

        assertThat(expired).isTrue();
        var captor = ArgumentCaptor.forClass(LiveCancelledEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        var event = captor.getValue();
        assertThat(event.liveId()).isEqualTo(live.getId());
        assertThat(event.sellerId()).isEqualTo(SELLER_ID);
        assertThat(event.title()).isEqualTo("Morning Show");
        assertThat(event.subscriberIds()).containsExactly(subscriber1, subscriber2);
        assertThat(event.wasLive()).isFalse();
        assertThat(event.noShow()).isTrue();
        assertThat(event.occurredAt()).isEqualTo(NOW);
        verify(saveLiveSubscriptionPort).deleteAllByLiveId(live.getId());
    }

    @Test
    void expire_withNoSubscribers_stillPublishesSoTheSellerIsNotified() {
        when(saveLivePort.markNoShowIfStillScheduled(live.getId(), CUTOFF, NOW)).thenReturn(true);
        when(noShowPolicy.isStale(live.getScheduledAt())).thenReturn(false);
        when(loadLiveSubscriptionPort.loadSubscriberIdsByLiveId(live.getId())).thenReturn(List.of());

        sut.expire(live, CUTOFF);

        var captor = ArgumentCaptor.forClass(LiveCancelledEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().subscriberIds()).isEmpty();
        assertThat(captor.getValue().noShow()).isTrue();
        verify(saveLivePort, never()).save(any());
    }
}
