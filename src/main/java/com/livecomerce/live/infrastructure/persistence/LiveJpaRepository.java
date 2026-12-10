package com.livecomerce.live.infrastructure.persistence;

import com.livecomerce.live.domain.CancellationReason;
import com.livecomerce.live.domain.Live;
import com.livecomerce.live.domain.LiveStatus;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface LiveJpaRepository extends JpaRepository<Live, UUID> {

    List<Live> findBySellerId(UUID sellerId);

    List<Live> findBySellerIdAndStatus(UUID sellerId, LiveStatus status);

    long countBySellerIdAndStatus(UUID sellerId, LiveStatus status);

    /** Native so the rule stays textually identical to the V70 seller directory backfill. */
    @Query(value = """
            SELECT id FROM lives
            WHERE seller_id = :sellerId AND status IN ('LIVE', 'RECONNECTING')
            ORDER BY started_at DESC NULLS LAST, id DESC
            LIMIT 1
            """, nativeQuery = true)
    Optional<UUID> findActiveLiveIdBySellerId(@Param("sellerId") UUID sellerId);

    /** The seller's lives, most recent activity first (end, else start, else schedule), then id desc. */
    @Query(value = "SELECT l FROM Live l WHERE l.sellerId = :sellerId " +
                   "ORDER BY COALESCE(l.endedAt, l.startedAt, l.scheduledAt) DESC NULLS LAST, l.id DESC",
           countQuery = "SELECT COUNT(l) FROM Live l WHERE l.sellerId = :sellerId")
    Page<Live> findPageBySellerIdRecentFirst(@Param("sellerId") UUID sellerId, Pageable pageable);

    /** Same order as {@link #findPageBySellerIdRecentFirst}, restricted to one status. */
    @Query(value = "SELECT l FROM Live l WHERE l.sellerId = :sellerId AND l.status = :status " +
                   "ORDER BY COALESCE(l.endedAt, l.startedAt, l.scheduledAt) DESC NULLS LAST, l.id DESC",
           countQuery = "SELECT COUNT(l) FROM Live l WHERE l.sellerId = :sellerId AND l.status = :status")
    Page<Live> findPageBySellerIdAndStatusRecentFirst(@Param("sellerId") UUID sellerId,
                                                      @Param("status") LiveStatus status,
                                                      Pageable pageable);

    /** The seller's lives in one status, soonest scheduled first (unscheduled last), then id desc. */
    @Query(value = "SELECT l FROM Live l WHERE l.sellerId = :sellerId AND l.status = :status " +
                   "ORDER BY l.scheduledAt ASC NULLS LAST, l.id DESC",
           countQuery = "SELECT COUNT(l) FROM Live l WHERE l.sellerId = :sellerId AND l.status = :status")
    Page<Live> findPageBySellerIdAndStatusSoonestFirst(@Param("sellerId") UUID sellerId,
                                                       @Param("status") LiveStatus status,
                                                       Pageable pageable);

    /** Rows of {@code [id, title]}. */
    @Query("SELECT l.id, l.title FROM Live l WHERE l.id IN :ids")
    List<Object[]> findTitlesByIdIn(@Param("ids") Collection<UUID> ids);

    Optional<Live> findByAgoraChannelId(String agoraChannelId);

    Optional<Live> findByIvsChannelArnAndStatusIn(String ivsChannelArn, Collection<LiveStatus> statuses);

    Page<Live> findByStatus(LiveStatus status, Pageable pageable);

    /** {@code scheduledAt >= cutoff} also excludes lives without a scheduled date. */
    Page<Live> findByStatusAndScheduledAtGreaterThanEqual(LiveStatus status, Instant cutoff, Pageable pageable);

    List<Live> findByStatusAndScheduledAtLessThanOrderByScheduledAtAsc(LiveStatus status, Instant cutoff, Limit limit);

    /**
     * Conditional SCHEDULED → CANCELLED(NO_SHOW) transition; the WHERE clause makes it race-safe
     * against a concurrent start/cancel. Bumps {@code version} so a stale in-memory copy of the
     * live fails its optimistic-lock check instead of overwriting the cancellation.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Live l SET l.status = :cancelled, l.cancellationReason = :reason, " +
           "l.updatedAt = :now, l.version = l.version + 1 " +
           "WHERE l.id = :id AND l.status = :scheduled AND l.scheduledAt < :cutoff")
    int markNoShowIfStillScheduled(@Param("id") UUID id,
                                   @Param("cutoff") Instant cutoff,
                                   @Param("now") OffsetDateTime now,
                                   @Param("scheduled") LiveStatus scheduled,
                                   @Param("cancelled") LiveStatus cancelled,
                                   @Param("reason") CancellationReason reason);

    Page<Live> findByStatusAndCategoryId(LiveStatus status, UUID categoryId, Pageable pageable);

    Page<Live> findByStatusAndCategoryIdAndScheduledAtGreaterThanEqual(
            LiveStatus status, UUID categoryId, Instant cutoff, Pageable pageable);

    List<Live> findByStatusAndStreamEndedAtLessThanEqual(LiveStatus status, Instant cutoff);

    /** Rows of {@code [categoryId, count]}; uncategorized lives excluded, busiest category first. */
    @Query("SELECT l.categoryId, COUNT(l) FROM Live l " +
           "WHERE l.status = :status AND l.categoryId IS NOT NULL " +
           "GROUP BY l.categoryId ORDER BY COUNT(l) DESC, l.categoryId ASC")
    List<Object[]> countByStatusGroupedByCategory(@Param("status") LiveStatus status);

    /**
     * Rows of {@code [categoryId, count]} using the same filter as the upcoming feed
     * (SCHEDULED with {@code scheduledAt >= cutoff}); uncategorized lives excluded, busiest category first.
     */
    @Query("SELECT l.categoryId, COUNT(l) FROM Live l " +
           "WHERE l.status = com.livecomerce.live.domain.LiveStatus.SCHEDULED " +
           "AND l.scheduledAt >= :cutoff AND l.categoryId IS NOT NULL " +
           "GROUP BY l.categoryId ORDER BY COUNT(l) DESC, l.categoryId ASC")
    List<Object[]> countUpcomingGroupedByCategory(@Param("cutoff") Instant cutoff);
}
