package com.livecomerce.notification.infrastructure.persistence;

import com.livecomerce.notification.domain.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

interface NotificationJpaRepository extends JpaRepository<Notification, UUID> {

    Page<Notification> findByUserId(UUID userId, Pageable pageable);

    /** Served by the {@code (user_id, seq)} index. */
    @Query("SELECT COALESCE(MAX(n.seq), 0L) FROM Notification n WHERE n.userId = :userId")
    long findMaxSeqByUserId(@Param("userId") UUID userId);

    /** The user's rows after the cursor, oldest first, at most {@code limit}. Served by the {@code (user_id, seq)} index. */
    @Query(value = """
            SELECT * FROM notifications
             WHERE user_id = :userId AND seq > :afterSeq
             ORDER BY seq
             LIMIT :limit
            """, nativeQuery = true)
    List<Notification> findByUserIdAfterSeq(@Param("userId") UUID userId,
                                            @Param("afterSeq") long afterSeq,
                                            @Param("limit") int limit);

    /**
     * The overlap window at or below the cursor (contract 3.5, D3): the user's rows within the last 50
     * {@code seq} values (global sequence) or created up to 30 s before the cursor row. The cursor row
     * is looked up among the user's own rows only: when it no longer exists, or the client-supplied
     * cursor points at another user's row, the subquery is {@code NULL} and only the {@code seq} branch
     * applies. Capped at {@code limit} rows, the closest below the cursor (where a late commit hides),
     * returned in descending {@code seq} order.
     */
    @Query(value = """
            SELECT * FROM notifications
             WHERE user_id = :userId AND seq <= :atOrBelowSeq
               AND (seq > :atOrBelowSeq - 50
                    OR created_at >= (SELECT created_at FROM notifications
                                       WHERE seq = :atOrBelowSeq AND user_id = :userId)
                                     - interval '30 seconds')
             ORDER BY seq DESC
             LIMIT :limit
            """, nativeQuery = true)
    List<Notification> findOverlapAtOrBelowSeq(@Param("userId") UUID userId,
                                               @Param("atOrBelowSeq") long atOrBelowSeq,
                                               @Param("limit") int limit);

    /**
     * Race-safe idempotent insert: a second row with the same {@code dedupe_key} is skipped by the
     * database instead of raising a constraint violation, so the transaction is never marked
     * rollback-only. {@code seq} is left out, so the identity assigns it as on any insert. The
     * conflict target repeats the partial index's predicate, which PostgreSQL needs to infer it.
     *
     * @return 1 when the notification was inserted, 0 when the key already existed
     */
    @Modifying
    @Query(value = """
            INSERT INTO notifications (id, user_id, type, live_id, payload, is_read, created_at, dedupe_key)
            VALUES (:id, :userId, :type, :liveId, CAST(:payload AS jsonb), false, :createdAt, :dedupeKey)
            ON CONFLICT (dedupe_key) WHERE dedupe_key IS NOT NULL DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("id") UUID id,
                       @Param("userId") UUID userId,
                       @Param("type") String type,
                       @Param("liveId") UUID liveId,
                       @Param("payload") String payload,
                       @Param("createdAt") OffsetDateTime createdAt,
                       @Param("dedupeKey") String dedupeKey);
}
