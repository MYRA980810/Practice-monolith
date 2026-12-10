package com.livecomerce.notification.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.livecomerce.live.LiveCancelledEvent;
import com.livecomerce.live.LiveReconnectingEvent;
import com.livecomerce.live.LiveStartedEvent;
import com.livecomerce.notification.application.port.out.SaveNotificationPort;
import com.livecomerce.notification.application.port.out.SendRtmPeerMessagePort;
import com.livecomerce.notification.domain.Notification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LiveEventListenerTest {

    @Mock SaveNotificationPort    saveNotificationPort;
    @Mock SendRtmPeerMessagePort  sendRtmPeerMessagePort;
    @Spy  ObjectMapper            objectMapper = new ObjectMapper();
    @InjectMocks LiveEventListener sut;

    private static final UUID LIVE_ID  = UUID.randomUUID();
    private static final UUID SELLER_ID = UUID.randomUUID();

    @Test
    @SuppressWarnings("null")
    void onLiveStarted_withSubscribers_savesNotificationsAndSendsPeerMessages() {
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

        verify(sendRtmPeerMessagePort, times(2)).sendPeerMessage(anyString(), anyString());
        verify(sendRtmPeerMessagePort).sendPeerMessage(eq(subscriber1.toString()), anyString());
        verify(sendRtmPeerMessagePort).sendPeerMessage(eq(subscriber2.toString()), anyString());
    }

    @Test
    void onLiveStarted_withNoSubscribers_doesNothing() {
        var event = new LiveStartedEvent(LIVE_ID, SELLER_ID, "Empty", List.of(), Instant.now());

        sut.on(event);

        verify(saveNotificationPort, never()).save(any());
        verify(sendRtmPeerMessagePort, never()).sendPeerMessage(anyString(), anyString());
    }

    @Test
    @SuppressWarnings("null")
    void onLiveCancelled_withSubscribers_savesNotificationsAndSendsPeerMessages() {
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

        verify(sendRtmPeerMessagePort).sendPeerMessage(eq(subscriber1.toString()), anyString());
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
        verify(sendRtmPeerMessagePort, never()).sendPeerMessage(eq(sellerId.toString()), anyString());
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

        verify(sendRtmPeerMessagePort).sendPeerMessage(eq(sellerId.toString()), anyString());
        verify(sendRtmPeerMessagePort).sendPeerMessage(eq(subscriber1.toString()), anyString());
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
        verify(sendRtmPeerMessagePort).sendPeerMessage(eq(sellerId.toString()), anyString());
    }

    @Test
    void onLiveCancelled_withNoSubscribers_doesNothing() {
        var event = new LiveCancelledEvent(
                LIVE_ID, UUID.randomUUID(), "Empty", List.of(), false, Instant.now(), false);

        sut.on(event);

        verify(saveNotificationPort, never()).save(any());
        verify(sendRtmPeerMessagePort, never()).sendPeerMessage(anyString(), anyString());
    }

    @Test
    @SuppressWarnings("null")
    void onLiveReconnecting_savesNotificationAndSendsPeerMessageToSeller() {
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

        verify(sendRtmPeerMessagePort).sendPeerMessage(eq(sellerId.toString()), anyString());
    }
}
