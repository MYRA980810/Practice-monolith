package com.livecomerce.notification.application;

import com.livecomerce.live.LiveOrderConfirmedEvent;
import com.livecomerce.notification.application.port.out.SaveNotificationPort;
import com.livecomerce.notification.domain.Notification;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import java.math.RoundingMode;
import java.util.Map;

/**
 * Persists the seller's {@code order-confirmed} notification after a purchase inside a live
 * commits. The payload keeps the retired Agora peer message's shape plus the additive
 * {@code orderId}, {@code liveId} and {@code currency} fields.
 *
 * <p>Idempotent: the notification is keyed by {@code orderId}, so a publication resubmitted by
 * {@code OrderConfirmedNotificationRetryJob} (after a listener failure or a crash) never
 * duplicates it. A failure is logged and rethrown, which leaves the publication incomplete for
 * that job to retry.
 */
@Component
@RequiredArgsConstructor
public class LiveOrderEventListener {

    static final String TYPE = "order-confirmed";

    private static final Logger log = LoggerFactory.getLogger(LiveOrderEventListener.class);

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
        var notification = Notification.createDeduplicated(
                event.sellerId(), TYPE, event.liveId(), payload, dedupeKey(event));
        try {
            if (!saveNotificationPort.saveIfAbsent(notification)) {
                log.info("Order-confirmed notification for order {} already exists; skipped", event.orderId());
            }
        } catch (RuntimeException e) {
            log.error("Failed to persist order-confirmed notification for order {} (seller {}); "
                    + "the publication stays incomplete and will be retried", event.orderId(), event.sellerId(), e);
            throw e;
        }
    }

    static String dedupeKey(LiveOrderConfirmedEvent event) {
        return TYPE + ":" + event.orderId();
    }
}
