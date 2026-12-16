package com.livecomerce.notification.application;

import com.livecomerce.live.LiveCancelledEvent;
import com.livecomerce.live.LiveReconnectingEvent;
import com.livecomerce.live.LiveStartedEvent;
import com.livecomerce.notification.application.port.out.LoadNotificationPort;
import com.livecomerce.notification.application.port.out.PublishNoticePort;
import com.livecomerce.notification.application.port.out.SaveNotificationPort;
import com.livecomerce.notification.domain.Notification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LiveEventListenerTest {

    @Mock SaveNotificationPort    saveNotificationPort;
    @Mock LoadNotificationPort   loadNotificationPort;
    @Mock PublishNoticePort      publishNoticePort;
    LiveEventListener sut;

    @BeforeEach
    void setUp() {
        sut = new LiveEventListener(new NotificationCreator(saveNotificationPort, loadNotificationPort, publishNoticePort));
    }

    private static final UUID LIVE_ID  = UUID.randomUUID();
    private static final UUID SELLER_ID = UUID.randomUUID();

    @Test
    void dependsOnlyOnTheNotificationCreator_noRealTimePushPort() {
        var constructors = LiveEventListener.class.getDeclaredConstructors();
        assertThat(constructors).hasSize(1);
        assertThat(constructors[0].getParameterTypes()).containsExactly(NotificationCreator.class);
    }

    @Test
    @SuppressWarnings("null")
    void onLiveStarted_withSubscribers_savesNotifications() {
        var subscriber1 = UUID.randomUUID();
        var subscriber2 = UUID.randomUUID();
        var event = new LiveStartedEvent(LIVE_ID, SELLER_ID, "Flash Sale", List.of(subscriber1, subscriber2), Instant.now());
        when(saveNotificationPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        sut.on(event);

        var captor = ArgumentCaptor.forClass(Notification.class);
        verify(saveNotificationPort, times(2)).save(captor.capture());
        var notifications = captor.getAllValues();
        assertThat(notifications).extracting(Notification::getType).containsOnly("live-started");
        assertThat(notifications).extracting(Notification::getLiveId).containsOnly(LIVE_ID);
        assertThat(notifications).extracting(Notification::getUserId)
                .containsExactlyInAnyOrder(subscriber1, subscriber2);

        assertThat(notifications.get(0).getPayload())
                .containsEntry("sellerId", SELLER_ID.toString())
                .doesNotContainKey("storeId");
    }

    @Test
    void onLiveStarted_withNoSubscribers_doesNothing() {
        var event = new LiveStartedEvent(LIVE_ID, SELLER_ID, "Empty", List.of(), Instant.now());

        sut.on(event);

        verify(saveNotificationPort, never()).save(any());
    }

    @Test
    @SuppressWarnings("null")
    void onLiveCancelled_withSubscribers_savesNotifications() {
        var subscriber1 = UUID.randomUUID();
        var event = new LiveCancelledEvent(
                LIVE_ID, UUID.randomUUID(), "My Show", List.of(subscriber1), false, Instant.now(), false);
        when(saveNotificationPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        sut.on(event);

        var captor = ArgumentCaptor.forClass(Notification.class);
        verify(saveNotificationPort).save(captor.capture());
        var notification = captor.getValue();
        assertThat(notification.getType()).isEqualTo("live-cancelled");
        assertThat(notification.getLiveId()).isEqualTo(LIVE_ID);
        assertThat(notification.getUserId()).isEqualTo(subscriber1);
    }

    @Test
    @SuppressWarnings("null")
    void onLiveCancelled_bySeller_buyerPayloadCarriesSellerReasonAndSellerIsNotNotified() {
        var sellerId    = UUID.randomUUID();
        var subscriber1 = UUID.randomUUID();
        var event = new LiveCancelledEvent(
                LIVE_ID, sellerId, "My Show", List.of(subscriber1), false, Instant.now(), false);
        when(saveNotificationPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        sut.on(event);

        var captor = ArgumentCaptor.forClass(Notification.class);
        verify(saveNotificationPort).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(subscriber1);
        assertThat(captor.getValue().getPayload())
                .containsEntry("type", "live-cancelled")
                .containsEntry("reason", "SELLER");
    }

    @Test
    @SuppressWarnings("null")
    void onLiveCancelled_noShow_notifiesSellerAndBuyersWithNoShowReason() {
        var sellerId    = UUID.randomUUID();
        var subscriber1 = UUID.randomUUID();
        var event = new LiveCancelledEvent(
                LIVE_ID, sellerId, "My Show", List.of(subscriber1), false, Instant.now(), true);
        when(saveNotificationPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        sut.on(event);

        var captor = ArgumentCaptor.forClass(Notification.class);
        verify(saveNotificationPort, times(2)).save(captor.capture());
        var seller = captor.getAllValues().get(0);
        assertThat(seller.getUserId()).isEqualTo(sellerId);
        assertThat(seller.getType()).isEqualTo("live-no-show");
        assertThat(seller.getLiveId()).isEqualTo(LIVE_ID);
        assertThat(seller.getPayload())
                .containsEntry("type", "live-no-show")
                .containsEntry("liveId", LIVE_ID.toString())
                .containsEntry("title", "My Show");
        var buyer = captor.getAllValues().get(1);
        assertThat(buyer.getUserId()).isEqualTo(subscriber1);
        assertThat(buyer.getType()).isEqualTo("live-cancelled");
        assertThat(buyer.getPayload()).containsEntry("reason", "NO_SHOW");
    }

    @Test
    @SuppressWarnings("null")
    void onLiveCancelled_noShowWithNoSubscribers_stillNotifiesSeller() {
        var sellerId = UUID.randomUUID();
        var event = new LiveCancelledEvent(
                LIVE_ID, sellerId, "Lonely Show", List.of(), false, Instant.now(), true);
        when(saveNotificationPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        sut.on(event);

        var captor = ArgumentCaptor.forClass(Notification.class);
        verify(saveNotificationPort).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(sellerId);
        assertThat(captor.getValue().getType()).isEqualTo("live-no-show");
    }

    @Test
    void onLiveCancelled_withNoSubscribers_doesNothing() {
        var event = new LiveCancelledEvent(
                LIVE_ID, UUID.randomUUID(), "Empty", List.of(), false, Instant.now(), false);

        sut.on(event);

        verify(saveNotificationPort, never()).save(any());
    }

    @Test
    @SuppressWarnings("null")
    void onLiveReconnecting_savesNotificationForSeller() {
        var sellerId = UUID.randomUUID();
        var event = new LiveReconnectingEvent(LIVE_ID, sellerId, "stream_disconnected");
        when(saveNotificationPort.save(any())).thenAnswer(inv -> inv.getArgument(0));

        sut.on(event);

        var captor = ArgumentCaptor.forClass(Notification.class);
        verify(saveNotificationPort).save(captor.capture());
        var notification = captor.getValue();
        assertThat(notification.getType()).isEqualTo("live-reconnecting");
        assertThat(notification.getLiveId()).isEqualTo(LIVE_ID);
        assertThat(notification.getUserId()).isEqualTo(sellerId);
    }
}
