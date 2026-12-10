package com.livecomerce.live.application.port.out;

import com.livecomerce.live.domain.Live;
import com.livecomerce.live.domain.LiveStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LoadLivePort {

    Optional<Live> loadById(UUID id);

    Optional<Live> loadByAgoraChannelId(String agoraChannelId);

    Optional<Live> loadActiveByIvsChannelArn(String ivsChannelArn);

    List<Live> loadBySellerId(UUID sellerId);

    List<Live> loadBySellerIdAndStatus(UUID sellerId, LiveStatus status);

    /**
     * A page of the seller's lives in any status, most recent activity first: by the latest of
     * {@code endedAt}, {@code startedAt}, {@code scheduledAt} (in that precedence) descending,
     * lives with none of them last, ties broken by id descending. The pageable's sort is ignored.
     */
    Page<Live> loadBySellerId(UUID sellerId, Pageable pageable);

    /**
     * A page of the seller's lives in {@code status}. {@code SCHEDULED} lives come soonest first
     * ({@code scheduledAt} ascending, unscheduled last); every other status uses the order of
     * {@link #loadBySellerId(UUID, Pageable)}. Ties are broken by id descending; the pageable's
     * sort is ignored.
     */
    Page<Live> loadBySellerIdAndStatus(UUID sellerId, LiveStatus status, Pageable pageable);

    Page<Live> loadByStatus(LiveStatus status, Pageable pageable);

    /**
     * SCHEDULED lives whose {@code scheduledAt} is at or after {@code cutoff} (so never null);
     * lives scheduled earlier are overdue no-shows and are excluded.
     */
    Page<Live> loadUpcoming(Instant cutoff, Pageable pageable);

    /**
     * Up to {@code limit} SCHEDULED lives whose {@code scheduledAt} is strictly before {@code cutoff}
     * (the complement of {@link #loadUpcoming}), oldest {@code scheduledAt} first.
     */
    List<Live> loadOverdueScheduled(Instant cutoff, int limit);

    /** Same as {@link #loadByStatus} but restricted to one category; uncategorized lives are excluded. */
    Page<Live> loadByStatusAndCategory(LiveStatus status, UUID categoryId, Pageable pageable);

    /** Same as {@link #loadUpcoming} but restricted to one category; uncategorized lives are excluded. */
    Page<Live> loadUpcomingByCategory(UUID categoryId, Instant cutoff, Pageable pageable);

    /** Lives still marked LIVE whose stream-ended signal is older than {@code cutoff}. */
    List<Live> loadStaleLive(Instant cutoff);

    /** Lives in RECONNECTING whose reconnection window has expired — second timeout. */
    List<Live> loadStaleReconnecting(Instant cutoff);

    /**
     * Number of lives in {@code status} per category; uncategorized lives are excluded.
     * Ordered by count descending, ties broken by category id ascending.
     */
    List<CategoryLiveCount> countByStatusGroupedByCategory(LiveStatus status);

    /**
     * Number of upcoming lives per category, using the same filter as {@link #loadUpcoming}
     * (SCHEDULED with {@code scheduledAt} at or after {@code cutoff}); uncategorized lives are excluded.
     * Ordered by count descending, ties broken by category id ascending.
     */
    List<CategoryLiveCount> countUpcomingGroupedByCategory(Instant cutoff);

    record CategoryLiveCount(UUID categoryId, long count) {}
}
