package com.livecomerce.notification.infrastructure.scheduler;

import com.livecomerce.live.LiveOrderConfirmedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.modulith.events.EventPublication;
import org.springframework.modulith.events.IncompleteEventPublications;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class OrderConfirmedNotificationRetryJobTest {

    private static final Instant  NOW     = Instant.parse("2026-12-13T12:00:00Z");
    private static final Duration MIN_AGE = Duration.ofMinutes(5);

    @Mock IncompleteEventPublications incompletePublications;

    private OrderConfirmedNotificationRetryJob job() {
        return new OrderConfirmedNotificationRetryJob(
                incompletePublications, MIN_AGE, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void resubmits_staleOrderConfirmedPublications() {
        assertThat(resubmittedFilter().test(publication(orderConfirmed(), NOW.minus(MIN_AGE)))).isTrue();
        assertThat(resubmittedFilter().test(publication(orderConfirmed(), NOW.minus(Duration.ofHours(3))))).isTrue();
    }

    @Test
    void skips_orderConfirmedPublicationsYoungerThanMinAge_whoseListenerMayStillBeRunning() {
        assertThat(resubmittedFilter().test(publication(orderConfirmed(), NOW.minusSeconds(60)))).isFalse();
    }

    @Test
    void skips_publicationsOfAnyOtherEventType() {
        assertThat(resubmittedFilter().test(publication("some other event", NOW.minus(Duration.ofHours(3))))).isFalse();
        assertThat(resubmittedFilter().test(publication(new OtherEvent(UUID.randomUUID()), NOW.minus(Duration.ofHours(3)))))
                .isFalse();
    }

    @Test
    void resubmitFailure_isSwallowed_soTheNextTickRetries() {
        doThrow(new IllegalStateException("db down")).when(incompletePublications).resubmitIncompletePublications(any());

        assertThatCode(() -> job().resubmitIncompleteOrderConfirmedPublications()).doesNotThrowAnyException();
    }

    record OtherEvent(UUID orderId) {}

    @SuppressWarnings("unchecked")
    private Predicate<EventPublication> resubmittedFilter() {
        job().resubmitIncompleteOrderConfirmedPublications();
        var captor = ArgumentCaptor.forClass(Predicate.class);
        verify(incompletePublications).resubmitIncompletePublications(captor.capture());
        org.mockito.Mockito.clearInvocations(incompletePublications);
        return captor.getValue();
    }

    private static LiveOrderConfirmedEvent orderConfirmed() {
        return new LiveOrderConfirmedEvent(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), "Shirt", 1, new BigDecimal("10.00"), "MXN");
    }

    private static EventPublication publication(Object event, Instant publishedAt) {
        return new EventPublication() {
            @Override public UUID getIdentifier() { return UUID.randomUUID(); }
            @Override public Object getEvent() { return event; }
            @Override public Instant getPublicationDate() { return publishedAt; }
            @Override public Optional<Instant> getCompletionDate() { return Optional.empty(); }
        };
    }
}
