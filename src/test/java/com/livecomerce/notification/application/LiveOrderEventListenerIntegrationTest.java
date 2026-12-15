package com.livecomerce.notification.application;

import com.livecomerce.live.LiveOrderConfirmedEvent;
import com.livecomerce.notification.application.port.out.SaveNotificationPort;
import com.livecomerce.realtime.PersonalNotice;
import com.livecomerce.realtime.PersonalNoticePublisher;
import com.livecomerce.testsupport.PostgresTestcontainer;
import com.livecomerce.testsupport.RedisTestcontainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * The after-commit wiring of {@link LiveOrderEventListener} against the real event publication
 * registry and Flyway-migrated PostgreSQL. The purchase transaction is simulated with a
 * {@link TransactionTemplate} that publishes {@link LiveOrderConfirmedEvent} exactly as
 * {@code BuyLiveProductService} does (inside the transaction), then commits or rolls back.
 *
 * <p>Nothing runs in a test transaction: every row is committed and deleted after each test.
 * The retry job's scheduler is pushed out of the test's lifetime; the job is invoked directly.
 */
@ApplicationModuleTest
@ActiveProfiles("test")
@Import({PostgresTestcontainer.class, RedisTestcontainer.class})
@TestPropertySource(properties = {
        "notification.order-confirmed.retry-ms=86400000",
        "notification.order-confirmed.retry-min-age=PT0S"
})
class LiveOrderEventListenerIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    @Autowired ApplicationEventPublisher eventPublisher;
    @Autowired TransactionTemplate       transactionTemplate;
    @Autowired JdbcTemplate              jdbc;
    @Autowired ApplicationContext        context;

    @MockitoSpyBean SaveNotificationPort saveNotificationPort;
    /** The realtime module is not part of this module test; the real adapters are covered in their own tests. */
    @MockitoBean PersonalNoticePublisher personalNoticePublisher;

    private UUID sellerId;
    private UUID liveId;

    @BeforeEach
    void seedSellerAndLive() {
        sellerId = UUID.randomUUID();
        liveId   = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', 'SELLER', 'Test', 'Seller')
                """, sellerId, "order-confirmed-it-" + sellerId + "@test.com");
        jdbc.update("INSERT INTO lives (id, seller_id, title, status) VALUES (?, ?, 'Live', 'LIVE')", liveId, sellerId);
    }

    @AfterEach
    void deleteCommittedRows() {
        jdbc.update("DELETE FROM event_publication WHERE serialized_event LIKE ?", "%" + sellerId + "%");
        jdbc.update("DELETE FROM notifications WHERE user_id = ?", sellerId);
        jdbc.update("DELETE FROM lives WHERE id = ?", liveId);
        jdbc.update("DELETE FROM users WHERE id = ?", sellerId);
    }

    @Test
    void committedPurchase_persistsExactlyOneOrderConfirmedNotificationForTheSeller() {
        var event = event();

        transactionTemplate.executeWithoutResult(status -> eventPublisher.publishEvent(event));

        await().atMost(TIMEOUT).until(() -> publicationCompleted(event));
        assertThat(notificationsFor(event)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM notifications WHERE user_id = ? AND type = 'order-confirmed'",
                Long.class, sellerId)).isEqualTo(1);
    }

    /** The native insert leaves seq to the database: the live notice must still carry it, once committed. */
    @Test
    void committedPurchase_publishesTheNoticeLiveOnce_withTheSeqTheDatabaseAssigned() {
        var event = event();

        transactionTemplate.executeWithoutResult(status -> eventPublisher.publishEvent(event));

        await().atMost(TIMEOUT).until(() -> publicationCompleted(event));
        var captor = ArgumentCaptor.forClass(PersonalNotice.class);
        verify(personalNoticePublisher, times(1)).publish(captor.capture());
        var notice = captor.getValue();
        assertThat(notice.userId()).isEqualTo(sellerId);
        assertThat(notice.type()).isEqualTo("order-confirmed");
        assertThat(notice.seq()).isEqualTo(jdbc.queryForObject(
                "SELECT seq FROM notifications WHERE dedupe_key = ?", Long.class, LiveOrderEventListener.dedupeKey(event)));
        assertThat(notice.payload()).containsEntry("orderId", event.orderId().toString());
    }

    @Test
    void purchaseRolledBackAfterPublishing_persistsNoNotification() {
        var rolledBack = event();
        var committed  = event();

        transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publishEvent(rolledBack);
            status.setRollbackOnly();
        });
        // A later committed purchase is fully processed: had the rolled-back one been dispatched,
        // it would have been too (dispatch is decided at transaction completion, before this point).
        transactionTemplate.executeWithoutResult(status -> eventPublisher.publishEvent(committed));
        await().atMost(TIMEOUT).until(() -> publicationCompleted(committed));

        assertThat(notificationsFor(rolledBack)).isZero();
        verify(personalNoticePublisher, times(1)).publish(any());
        assertThat(publicationsFor(rolledBack)).isZero();
        assertThat(notificationsFor(committed)).isEqualTo(1);
    }

    @Test
    void listenerFailure_leavesThePublicationIncomplete_andTheRetryJobDeliversItOnce() {
        var event = event();
        doThrow(new DataAccessResourceFailureException("db blip"))
                .doCallRealMethod()
                .when(saveNotificationPort).saveIfAbsent(any());

        transactionTemplate.executeWithoutResult(status -> eventPublisher.publishEvent(event));
        await().atMost(TIMEOUT).untilAsserted(() -> verify(saveNotificationPort, atLeastOnce()).saveIfAbsent(any()));
        await().atMost(TIMEOUT).until(() -> publicationsFor(event) == 1 && !publicationCompleted(event));
        assertThat(notificationsFor(event)).isZero();
        verify(personalNoticePublisher, never()).publish(any());

        runRetryJob();
        await().atMost(TIMEOUT).until(() -> publicationCompleted(event));
        assertThat(notificationsFor(event)).isEqualTo(1);
        verify(personalNoticePublisher, times(1)).publish(any());

        // A second resubmission of the (already delivered) event never duplicates it.
        doCallRealMethod().when(saveNotificationPort).saveIfAbsent(any());
        jdbc.update("UPDATE event_publication SET completion_date = NULL WHERE serialized_event LIKE ?",
                "%" + event.orderId() + "%");
        runRetryJob();
        await().atMost(TIMEOUT).until(() -> publicationCompleted(event));
        assertThat(notificationsFor(event)).isEqualTo(1);
        verify(personalNoticePublisher, times(1)).publish(any()); // a duplicate is not published again
    }

    private void runRetryJob() {
        // The job is package-private to its module's scheduler package; invoke its scheduled method.
        ReflectionTestUtils.invokeMethod(
                context.getBean("orderConfirmedNotificationRetryJob"), "resubmitIncompleteOrderConfirmedPublications");
    }

    private LiveOrderConfirmedEvent event() {
        return new LiveOrderConfirmedEvent(UUID.randomUUID(), liveId, sellerId, UUID.randomUUID(),
                "Shirt", 2, new BigDecimal("398.00"), "MXN");
    }

    private long notificationsFor(LiveOrderConfirmedEvent event) {
        return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE dedupe_key = ?",
                Long.class, LiveOrderEventListener.dedupeKey(event));
    }

    private long publicationsFor(LiveOrderConfirmedEvent event) {
        return jdbc.queryForObject("SELECT count(*) FROM event_publication WHERE serialized_event LIKE ?",
                Long.class, "%" + event.orderId() + "%");
    }

    private boolean publicationCompleted(LiveOrderConfirmedEvent event) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM event_publication
                 WHERE serialized_event LIKE ? AND completion_date IS NOT NULL
                """, Long.class, "%" + event.orderId() + "%") == 1;
    }
}
