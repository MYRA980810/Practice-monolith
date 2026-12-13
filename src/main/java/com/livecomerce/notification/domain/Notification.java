package com.livecomerce.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "notifications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notification implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "type", nullable = false, length = 50)
    private String type;

    @Column(name = "live_id")
    private UUID liveId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", columnDefinition = "jsonb")
    private Map<String, Object> payload;

    @Column(name = "is_read", nullable = false)
    private boolean isRead = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    /**
     * Monotonic cursor assigned by the database identity on insert and read back by Hibernate;
     * {@code null} until the entity is flushed.
     */
    @Generated(event = EventType.INSERT)
    @Column(name = "seq", insertable = false, updatable = false)
    private Long seq;

    /**
     * Idempotency key for notifications whose writer may run more than once (a resubmitted event
     * publication); unique when present. {@code null} for notifications that need no deduplication.
     */
    @Column(name = "dedupe_key", length = 120, updatable = false)
    private String dedupeKey;

    @Transient
    private boolean isNew = false;

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    void markNotNew() {
        this.isNew = false;
    }

    public static Notification create(UUID userId, String type, UUID liveId, Map<String, Object> payload) {
        var n = new Notification();
        n.id        = UUID.randomUUID();
        n.isNew     = true;
        n.userId    = userId;
        n.type      = type;
        n.liveId    = liveId;
        n.payload   = payload;
        n.isRead    = false;
        n.createdAt = OffsetDateTime.now();
        return n;
    }

    /**
     * Same as {@link #create} but carrying a {@code dedupeKey}: persisting it twice yields one
     * notification (see {@code SaveNotificationPort#saveIfAbsent}).
     */
    public static Notification createDeduplicated(UUID userId, String type, UUID liveId,
                                                  Map<String, Object> payload, String dedupeKey) {
        if (dedupeKey == null || dedupeKey.isBlank()) {
            throw new IllegalArgumentException("dedupeKey must not be blank");
        }
        var n = create(userId, type, liveId, payload);
        n.dedupeKey = dedupeKey;
        return n;
    }

    public void markRead() {
        this.isRead = true;
    }
}
