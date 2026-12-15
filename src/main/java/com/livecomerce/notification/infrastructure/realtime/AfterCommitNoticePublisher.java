package com.livecomerce.notification.infrastructure.realtime;

import com.livecomerce.notification.application.port.out.PublishNoticePort;
import com.livecomerce.notification.domain.Notification;
import com.livecomerce.realtime.PersonalNotice;
import com.livecomerce.realtime.PersonalNoticePublisher;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Publishes each notification to {@link PersonalNoticePublisher} right after the transaction that
 * saved it commits, so a notice never reaches a client before its row is visible, nor ever for a
 * rolled-back one. A plain {@link TransactionSynchronization} rather than a
 * {@code @TransactionalEventListener}: the Modulith event publication registry would persist a row
 * per notification for a notice that is already in the table and is recovered by replay.
 *
 * <p>Best effort: a failure (Redis down) is logged and counted, never propagated, so it cannot fail
 * the listener or the already-committed transaction. {@code seq} is assigned at INSERT (flush), so it
 * is read here, at commit, not when the publication is registered.
 */
@Component
class AfterCommitNoticePublisher implements PublishNoticePort {

    private static final Logger log = LoggerFactory.getLogger(AfterCommitNoticePublisher.class);

    private final PersonalNoticePublisher publisher;
    private final Counter                 failures;

    AfterCommitNoticePublisher(PersonalNoticePublisher publisher, MeterRegistry meterRegistry) {
        this.publisher = publisher;
        this.failures  = Counter.builder("notification.realtime.publish.failures")
                .description("Committed notifications that could not be published to the live stream")
                .register(meterRegistry);
    }

    @Override
    public void publishAfterCommit(Notification notification) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            // No surrounding transaction: the save committed on its own already.
            publish(notification);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                publish(notification);
            }
        });
    }

    private void publish(Notification notification) {
        try {
            var seq = notification.getSeq();
            if (seq == null) {
                failures.increment();
                log.warn("Notification {} has no seq after commit; not published live", notification.getId());
                return;
            }
            publisher.publish(new PersonalNotice(notification.getUserId(), notification.getId(), seq,
                    notification.getType(), notification.getLiveId(), notification.getCreatedAt(),
                    notification.isRead(), notification.getPayload()));
        } catch (RuntimeException e) {
            failures.increment();
            log.warn("Notification {} not published live (recovered by replay on reconnect): {}",
                    notification.getId(), e.getMessage());
        }
    }
}
