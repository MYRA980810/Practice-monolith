package com.livecomerce.notification.infrastructure.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.livecomerce.notification.application.port.out.LoadNotificationPort;
import com.livecomerce.notification.application.port.out.SaveNotificationPort;
import com.livecomerce.notification.domain.Notification;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
class NotificationPersistenceAdapter implements SaveNotificationPort, LoadNotificationPort {

    /** Plain mapper, like the one Hibernate uses for the entity's jsonb payload. */
    private static final ObjectMapper PAYLOAD_MAPPER = new ObjectMapper().findAndRegisterModules();

    private final NotificationJpaRepository repository;

    @Override
    @SuppressWarnings("null")
    public Notification save(Notification notification) {
        return repository.save(notification);
    }

    /**
     * INSERT ... ON CONFLICT DO NOTHING instead of save/saveAndFlush + catching the constraint
     * violation: a failed insert would mark the shared transaction rollback-only.
     */
    @Override
    @Transactional
    public boolean saveIfAbsent(Notification notification) {
        if (notification.getDedupeKey() == null) {
            throw new IllegalArgumentException("saveIfAbsent requires a dedupeKey");
        }
        return repository.insertIfAbsent(
                notification.getId(),
                notification.getUserId(),
                notification.getType(),
                notification.getLiveId(),
                toJson(notification.getPayload()),
                notification.getCreatedAt(),
                notification.getDedupeKey()) == 1;
    }

    @Override
    public Page<Notification> loadByUserId(UUID userId, Pageable pageable) {
        return repository.findByUserId(userId, pageable);
    }

    @Override
    @SuppressWarnings("null")
    public Optional<Notification> loadById(UUID id) {
        return repository.findById(id);
    }

    @Override
    public long maxSeqByUserId(UUID userId) {
        return repository.findMaxSeqByUserId(userId);
    }

    @Override
    public List<Notification> loadByUserIdAfterSeq(UUID userId, long afterSeq, int limit) {
        return repository.findByUserIdAfterSeq(userId, afterSeq, limit);
    }

    @Override
    public List<Notification> loadOverlapAtOrBelowSeq(UUID userId, long seq, int limit) {
        return repository.findOverlapAtOrBelowSeq(userId, seq, limit);
    }

    private static String toJson(Map<String, Object> payload) {
        try {
            return PAYLOAD_MAPPER.writeValueAsString(payload == null ? Map.of() : payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Notification payload is not serializable to JSON", e);
        }
    }
}
