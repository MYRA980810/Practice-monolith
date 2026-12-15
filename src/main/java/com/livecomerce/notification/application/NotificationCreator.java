package com.livecomerce.notification.application;

import com.livecomerce.notification.application.port.out.LoadNotificationPort;
import com.livecomerce.notification.application.port.out.PublishNoticePort;
import com.livecomerce.notification.application.port.out.SaveNotificationPort;
import com.livecomerce.notification.domain.Notification;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * The single way listeners create notifications: saves the row and registers its live publication
 * for the commit of the surrounding transaction. Keeps that logic out of every listener; payloads
 * are the listeners' business and pass through untouched.
 */
@Component
@RequiredArgsConstructor
public class NotificationCreator {

    private static final Logger log = LoggerFactory.getLogger(NotificationCreator.class);

    private final SaveNotificationPort saveNotificationPort;
    private final LoadNotificationPort loadNotificationPort;
    private final PublishNoticePort    publishNoticePort;

    public Notification create(UUID userId, String type, UUID liveId, Map<String, Object> payload) {
        var saved = saveNotificationPort.save(Notification.create(userId, type, liveId, payload));
        publishNoticePort.publishAfterCommit(saved);
        return saved;
    }

    /**
     * Idempotent variant for writers that may run twice: the notification is saved and published only
     * the first time.
     *
     * @return {@code true} when inserted, {@code false} when its {@code dedupeKey} already existed
     */
    public boolean createIfAbsent(Notification notification) {
        if (!saveNotificationPort.saveIfAbsent(notification)) {
            return false;
        }
        // The native insert leaves the entity without its seq: read the row back inside the transaction.
        try {
            loadNotificationPort.loadById(notification.getId()).ifPresentOrElse(
                    publishNoticePort::publishAfterCommit,
                    () -> log.warn("Notification {} not found after insert; not published live", notification.getId()));
        } catch (RuntimeException e) {
            log.warn("Notification {} could not be read back; not published live: {}",
                    notification.getId(), e.getMessage());
        }
        return true;
    }
}
