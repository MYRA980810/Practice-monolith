package com.livecomerce.notification.application;

import com.livecomerce.live.LiveOrderConfirmedEvent;
import com.livecomerce.notification.application.port.out.SaveNotificationPort;
import com.livecomerce.notification.domain.Notification;
import lombok.RequiredArgsConstructor;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import java.math.RoundingMode;
import java.util.Map;

/**
 * Persists the seller's {@code order-confirmed} notification after a purchase inside a live
 * commits. The payload keeps the retired Agora peer message's shape plus the additive
 * {@code orderId}, {@code liveId} and {@code currency} fields.
 */
@Component
@RequiredArgsConstructor
public class LiveOrderEventListener {

    static final String TYPE = "order-confirmed";

    private final SaveNotificationPort saveNotificationPort;

    @ApplicationModuleListener
    public void on(LiveOrderConfirmedEvent event) {
        var payload = Map.<String, Object>of(
                "type",          TYPE,
                "liveProductId", event.liveProductId().toString(),
                "productName",   event.productName(),
                "quantity",      event.quantity(),
                // Fixed scale so the amount reads the same live and after a round trip through jsonb.
                "totalAmount",   event.totalAmount().setScale(2, RoundingMode.HALF_UP),
                "orderId",       event.orderId().toString(),
                "liveId",        event.liveId().toString(),
                "currency",      event.currency()
        );
        saveNotificationPort.save(Notification.create(event.sellerId(), TYPE, event.liveId(), payload));
    }
}
