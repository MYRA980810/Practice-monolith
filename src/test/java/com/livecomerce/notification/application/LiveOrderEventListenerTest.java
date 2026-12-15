package com.livecomerce.notification.application;

import com.livecomerce.live.LiveOrderConfirmedEvent;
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
import org.springframework.dao.DataAccessResourceFailureException;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LiveOrderEventListenerTest {

    @Mock SaveNotificationPort         saveNotificationPort;
    @Mock LoadNotificationPort   loadNotificationPort;
    @Mock PublishNoticePort      publishNoticePort;
    LiveOrderEventListener sut;

    @BeforeEach
    void setUp() {
        sut = new LiveOrderEventListener(new NotificationCreator(saveNotificationPort, loadNotificationPort, publishNoticePort));
    }

    private static final UUID ORDER_ID        = UUID.randomUUID();
    private static final UUID LIVE_ID         = UUID.randomUUID();
    private static final UUID SELLER_ID       = UUID.randomUUID();
    private static final UUID LIVE_PRODUCT_ID = UUID.randomUUID();

    @Test
    void onLiveOrderConfirmed_savesOneOrderConfirmedNotificationForTheSeller() {
        sut.on(event(new BigDecimal("398.00")));

        var notification = savedNotification();
        assertThat(notification.getUserId()).isEqualTo(SELLER_ID);
        assertThat(notification.getType()).isEqualTo("order-confirmed");
        assertThat(notification.getLiveId()).isEqualTo(LIVE_ID);
    }

    @Test
    void onLiveOrderConfirmed_payloadKeepsTheAgoraShape_plusOrderIdLiveIdAndCurrency() {
        sut.on(event(new BigDecimal("398.00")));

        var payload = savedNotification().getPayload();
        assertThat(payload).containsOnlyKeys(
                "type", "liveProductId", "productName", "quantity", "totalAmount",
                "orderId", "liveId", "currency");
        assertThat(payload.get("type")).isEqualTo("order-confirmed");
        assertThat(payload.get("liveProductId")).isEqualTo(LIVE_PRODUCT_ID.toString());
        assertThat(payload.get("productName")).isEqualTo("Shirt");
        assertThat(payload.get("quantity")).isInstanceOf(Integer.class).isEqualTo(2);
        assertThat(payload.get("orderId")).isEqualTo(ORDER_ID.toString());
        assertThat(payload.get("liveId")).isEqualTo(LIVE_ID.toString());
        assertThat(payload.get("currency")).isEqualTo("MXN");
    }

    @Test
    void onLiveOrderConfirmed_totalAmountIsABigDecimalWithScaleTwo() {
        sut.on(event(new BigDecimal("398")));

        var total = savedNotification().getPayload().get("totalAmount");
        assertThat(total).isInstanceOf(BigDecimal.class);
        assertThat(((BigDecimal) total).scale()).isEqualTo(2);
        assertThat(total).hasToString("398.00");
    }

    @Test
    void onLiveOrderConfirmed_dedupesByOrderId_soARetriedPublicationNeverDuplicatesIt() {
        sut.on(event(new BigDecimal("398.00")));

        assertThat(savedNotification().getDedupeKey()).isEqualTo("order-confirmed:" + ORDER_ID);
    }

    @Test
    void onLiveOrderConfirmed_alreadyNotified_completesWithoutError() {
        when(saveNotificationPort.saveIfAbsent(any())).thenReturn(false);

        assertThatCode(() -> sut.on(event(new BigDecimal("398.00")))).doesNotThrowAnyException();
    }

    @Test
    void onLiveOrderConfirmed_saveFails_rethrowsSoThePublicationStaysIncompleteForRetry() {
        var failure = new DataAccessResourceFailureException("db down");
        when(saveNotificationPort.saveIfAbsent(any())).thenThrow(failure);

        assertThatThrownBy(() -> sut.on(event(new BigDecimal("398.00")))).isSameAs(failure);
    }

    private static LiveOrderConfirmedEvent event(BigDecimal totalAmount) {
        return new LiveOrderConfirmedEvent(
                ORDER_ID, LIVE_ID, SELLER_ID, LIVE_PRODUCT_ID, "Shirt", 2, totalAmount, "MXN");
    }

    private Notification savedNotification() {
        var captor = ArgumentCaptor.forClass(Notification.class);
        verify(saveNotificationPort).saveIfAbsent(captor.capture());
        return captor.getValue();
    }
}
