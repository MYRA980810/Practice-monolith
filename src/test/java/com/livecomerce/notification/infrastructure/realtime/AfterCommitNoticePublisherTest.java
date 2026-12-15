package com.livecomerce.notification.infrastructure.realtime;

import com.livecomerce.notification.domain.Notification;
import com.livecomerce.realtime.PersonalNotice;
import com.livecomerce.realtime.PersonalNoticePublisher;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AfterCommitNoticePublisherTest {

    @Mock PersonalNoticePublisher publisher;

    final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    final TransactionTemplate transaction = new TransactionTemplate(new NoOpTransactionManager());

    AfterCommitNoticePublisher sut;

    @BeforeEach
    void setUp() {
        sut = new AfterCommitNoticePublisher(publisher, meterRegistry);
    }

    private static Notification notification(UUID userId, Long seq) {
        var notification = Notification.create(userId, "live-started", UUID.randomUUID(),
                Map.of("type", "live-started", "title", "Shoes"));
        ReflectionTestUtils.setField(notification, "seq", seq);
        return notification;
    }

    @Test
    void commit_publishesOnceWithTheSeqAssignedByThenAndTheRowsContent() {
        var userId = UUID.randomUUID();
        var notification = notification(userId, null);

        transaction.executeWithoutResult(status -> {
            sut.publishAfterCommit(notification);
            // The INSERT happens at flush, before the commit: the seq exists only by then.
            ReflectionTestUtils.setField(notification, "seq", 42L);
            verifyNoInteractions(publisher);
        });

        var captor = ArgumentCaptor.forClass(PersonalNotice.class);
        verify(publisher).publish(captor.capture());
        var notice = captor.getValue();
        assertThat(notice.userId()).isEqualTo(userId);
        assertThat(notice.id()).isEqualTo(notification.getId());
        assertThat(notice.seq()).isEqualTo(42L);
        assertThat(notice.type()).isEqualTo("live-started");
        assertThat(notice.liveId()).isEqualTo(notification.getLiveId());
        assertThat(notice.createdAt()).isEqualTo(notification.getCreatedAt());
        assertThat(notice.read()).isFalse();
        assertThat(notice.payload()).isEqualTo(notification.getPayload());
    }

    @Test
    void rollback_neverPublishes() {
        transaction.executeWithoutResult(status -> {
            sut.publishAfterCommit(notification(UUID.randomUUID(), 1L));
            status.setRollbackOnly();
        });

        verifyNoInteractions(publisher);
    }

    @Test
    void severalNotificationsOfOneTransaction_arePublishedOneEachInRegistrationOrder() {
        var first = notification(UUID.randomUUID(), 1L);
        var second = notification(UUID.randomUUID(), 2L);

        transaction.executeWithoutResult(status -> {
            sut.publishAfterCommit(first);
            sut.publishAfterCommit(second);
        });

        InOrder order = inOrder(publisher);
        order.verify(publisher).publish(org.mockito.ArgumentMatchers.argThat(n -> n.id().equals(first.getId())));
        order.verify(publisher).publish(org.mockito.ArgumentMatchers.argThat(n -> n.id().equals(second.getId())));
        order.verifyNoMoreInteractions();
    }

    @Test
    void publisherFailure_neverBreaksTheCommit_andIsCounted() {
        doThrow(new IllegalStateException("redis down")).when(publisher).publish(any());

        assertThatCode(() -> transaction.executeWithoutResult(
                status -> sut.publishAfterCommit(notification(UUID.randomUUID(), 1L))))
                .doesNotThrowAnyException();

        assertThat(meterRegistry.get("notification.realtime.publish.failures").counter().count()).isEqualTo(1.0);
    }

    @Test
    void manyNotificationsOfOneTransaction_registerASingleSynchronization() {
        transaction.executeWithoutResult(status -> {
            for (long seq = 1; seq <= 50; seq++) sut.publishAfterCommit(notification(UUID.randomUUID(), seq));

            assertThat(TransactionSynchronizationManager.getSynchronizations()).hasSize(1);
        });

        verify(publisher, times(50)).publish(any());
    }

    /** Redis down: every publish would wait for the client timeout, so the first failure ends the batch. */
    @Test
    void firstTransportFailure_stopsTheBatch_countsTheSkippedOnes_andNeverPropagates() {
        var first = notification(UUID.randomUUID(), 1L);
        var second = notification(UUID.randomUUID(), 2L);
        var third = notification(UUID.randomUUID(), 3L);
        doThrow(new IllegalStateException("redis down")).when(publisher).publish(any());

        assertThatCode(() -> transaction.executeWithoutResult(status -> {
            sut.publishAfterCommit(first);
            sut.publishAfterCommit(second);
            sut.publishAfterCommit(third);
        })).doesNotThrowAnyException();

        verify(publisher, times(1)).publish(any());
        assertThat(meterRegistry.get("notification.realtime.publish.failures").counter().count()).isEqualTo(3.0);
    }

    @Test
    void separateTransactions_haveIndependentBatches() {
        doThrow(new IllegalStateException("redis down")).doNothing().when(publisher).publish(any());
        var second = notification(UUID.randomUUID(), 2L);

        transaction.executeWithoutResult(status -> {
            sut.publishAfterCommit(notification(UUID.randomUUID(), 1L));
            sut.publishAfterCommit(notification(UUID.randomUUID(), 11L));
        });
        transaction.executeWithoutResult(status -> sut.publishAfterCommit(second));

        verify(publisher).publish(org.mockito.ArgumentMatchers.argThat(n -> n.id().equals(second.getId())));
        verify(publisher, times(2)).publish(any());
    }

    @Test
    void notificationWithoutSeqAtCommit_isSkippedAndCounted() {
        transaction.executeWithoutResult(status -> sut.publishAfterCommit(notification(UUID.randomUUID(), null)));

        verify(publisher, never()).publish(any());
        assertThat(meterRegistry.get("notification.realtime.publish.failures").counter().count()).isEqualTo(1.0);
    }

    /** No surrounding transaction: the row was already committed by its own save, so publish right away. */
    @Test
    void withoutATransaction_publishesImmediately() {
        sut.publishAfterCommit(notification(UUID.randomUUID(), 7L));

        verify(publisher).publish(any());
    }

    /** Begins, commits and rolls back nothing, but runs the synchronizations like a real manager. */
    static final class NoOpTransactionManager extends AbstractPlatformTransactionManager {

        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { }
        @Override protected void doRollback(DefaultTransactionStatus status) { }

        @Override
        protected void doSetRollbackOnly(DefaultTransactionStatus status) { }
    }
}
