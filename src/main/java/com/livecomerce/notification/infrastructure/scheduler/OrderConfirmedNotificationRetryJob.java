package com.livecomerce.notification.infrastructure.scheduler;

import com.livecomerce.live.LiveOrderConfirmedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.modulith.events.EventPublication;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.function.Predicate;

/**
 * Resubmits incomplete {@link LiveOrderConfirmedEvent} publications, so the seller's
 * order-confirmed notification is not lost when its listener failed (database blip) or the JVM
 * died after the purchase committed but before the listener completed.
 *
 * <p>Scoped to this event type on purpose: the global
 * {@code spring.modulith.events.republish-outstanding-events-on-restart} would re-fire every
 * listener of the application, and not all of them are idempotent. Its only listener,
 * {@code LiveOrderEventListener}, dedupes by order id, so a resubmission never duplicates the
 * notification.
 *
 * <p>Only publications older than {@code min-age} are resubmitted, so a publication whose listener
 * is still running is normally left alone (a rare overlap is harmless: the listener is
 * idempotent). Assumes a single application instance (Railway): with several instances each one
 * would resubmit the same publications and a cross-instance lock would be needed.
 */
@Component
class OrderConfirmedNotificationRetryJob {

    private static final Logger log = LoggerFactory.getLogger(OrderConfirmedNotificationRetryJob.class);

    private final IncompleteEventPublications incompletePublications;
    private final Duration                    minAge;
    private final Clock                       clock;

    @Autowired
    OrderConfirmedNotificationRetryJob(
            IncompleteEventPublications incompletePublications,
            @Value("${notification.order-confirmed.retry-min-age:PT5M}") Duration minAge) {
        this(incompletePublications, minAge, Clock.systemUTC());
    }

    OrderConfirmedNotificationRetryJob(IncompleteEventPublications incompletePublications,
                                       Duration minAge, Clock clock) {
        this.incompletePublications = incompletePublications;
        this.minAge                 = minAge;
        this.clock                  = clock;
    }

    @Scheduled(fixedDelayString = "${notification.order-confirmed.retry-ms:300000}",
               initialDelayString = "${notification.order-confirmed.retry-ms:300000}")
    void resubmitIncompleteOrderConfirmedPublications() {
        try {
            incompletePublications.resubmitIncompletePublications(staleOrderConfirmed());
        } catch (Exception e) {
            log.warn("Order-confirmed notification retry: failed to resubmit incomplete publications; "
                    + "retrying next tick", e);
        }
    }

    /** Incomplete publications of {@link LiveOrderConfirmedEvent} published at least {@code minAge} ago. */
    Predicate<EventPublication> staleOrderConfirmed() {
        var cutoff = clock.instant().minus(minAge);
        return publication -> publication.getEvent() instanceof LiveOrderConfirmedEvent event
                && !publication.getPublicationDate().isAfter(cutoff)
                && logged(event);
    }

    /** {@code resubmitIncompletePublications} reports nothing back, so each match is logged here. */
    private static boolean logged(LiveOrderConfirmedEvent event) {
        log.warn("Resubmitting incomplete order-confirmed publication for order {} (seller {})",
                event.orderId(), event.sellerId());
        return true;
    }
}
