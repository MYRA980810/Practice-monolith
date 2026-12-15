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

import java.util.ArrayList;
import java.util.List;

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
            publishBatch(List.of(notification));
            return;
        }
        batchOfCurrentTransaction().add(notification);
    }

    /**
     * One batch, hence one synchronization, per transaction: a live with many subscribers saves one
     * notification each in a single transaction.
     */
    private Batch batchOfCurrentTransaction() {
        for (var synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            if (synchronization instanceof Batch batch && batch.owner() == this) {
                return batch;
            }
        }
        var batch = new Batch();
        TransactionSynchronizationManager.registerSynchronization(batch);
        return batch;
    }

    /**
     * Publishes in save order and stops at the first transport failure: with the transport down every
     * further publish would only wait for the client timeout, stalling the listener thread. The rest
     * are counted as failed and recovered by replay on reconnect.
     */
    private void publishBatch(List<Notification> notifications) {
        for (int i = 0; i < notifications.size(); i++) {
            var notification = notifications.get(i);
            var seq = notification.getSeq();
            if (seq == null) {
                failures.increment();
                log.warn("Notification {} has no seq after commit; not published live", notification.getId());
                continue;
            }
            try {
                publisher.publish(new PersonalNotice(notification.getUserId(), notification.getId(), seq,
                        notification.getType(), notification.getLiveId(), notification.getCreatedAt(),
                        notification.isRead(), notification.getPayload()));
            } catch (RuntimeException e) {
                int notPublished = notifications.size() - i;
                failures.increment(notPublished);
                log.warn("Live publication failed; {} notification(s) not published live, first {} "
                        + "(recovered by replay on reconnect): {}",
                        notPublished, notification.getId(), e.getMessage());
                return;
            }
        }
    }

    private final class Batch implements TransactionSynchronization {

        private final List<Notification> notifications = new ArrayList<>();

        AfterCommitNoticePublisher owner() {
            return AfterCommitNoticePublisher.this;
        }

        void add(Notification notification) {
            notifications.add(notification);
        }

        @Override
        public void afterCommit() {
            publishBatch(notifications);
        }
    }
}
