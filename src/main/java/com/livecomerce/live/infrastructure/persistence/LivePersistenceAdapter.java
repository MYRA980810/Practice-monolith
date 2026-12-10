package com.livecomerce.live.infrastructure.persistence;

import com.livecomerce.live.application.port.out.LoadLivePort;
import com.livecomerce.live.application.port.out.SaveLivePort;
import com.livecomerce.live.domain.CancellationReason;
import com.livecomerce.live.domain.Live;
import com.livecomerce.live.domain.LiveStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
class LivePersistenceAdapter implements SaveLivePort, LoadLivePort {

    private final LiveJpaRepository repository;

    @Override
    @SuppressWarnings("null")
    public Live save(Live live) {
        return repository.save(live);
    }

    @Override
    public boolean markNoShowIfStillScheduled(UUID liveId, Instant cutoff, Instant now) {
        return repository.markNoShowIfStillScheduled(liveId, cutoff, now.atOffset(ZoneOffset.UTC),
                LiveStatus.SCHEDULED, LiveStatus.CANCELLED, CancellationReason.NO_SHOW) == 1;
    }

    @Override
    @SuppressWarnings("null") // UUID is non-null by contract; JPA findById expects @NonNull
    public Optional<Live> loadById(UUID id) {
        return repository.findById(id);
    }

    @Override
    public Optional<Live> loadByAgoraChannelId(String agoraChannelId) {
        return repository.findByAgoraChannelId(agoraChannelId);
    }

    @Override
    public Optional<Live> loadActiveByIvsChannelArn(String ivsChannelArn) {
        return repository.findByIvsChannelArnAndStatusIn(
                ivsChannelArn, List.of(LiveStatus.LIVE, LiveStatus.RECONNECTING));
    }

    @Override
    public List<Live> loadBySellerId(UUID sellerId) {
        return repository.findBySellerId(sellerId);
    }

    @Override
    public List<Live> loadBySellerIdAndStatus(UUID sellerId, LiveStatus status) {
        return repository.findBySellerIdAndStatus(sellerId, status);
    }

    @Override
    public Page<Live> loadBySellerId(UUID sellerId, Pageable pageable) {
        return repository.findPageBySellerIdRecentFirst(sellerId, withoutSort(pageable));
    }

    @Override
    public Page<Live> loadBySellerIdAndStatus(UUID sellerId, LiveStatus status, Pageable pageable) {
        return status == LiveStatus.SCHEDULED
                ? repository.findPageBySellerIdAndStatusSoonestFirst(sellerId, status, withoutSort(pageable))
                : repository.findPageBySellerIdAndStatusRecentFirst(sellerId, status, withoutSort(pageable));
    }

    /** The seller pages have a fixed order (in the query): a client sort must not be appended to it. */
    private static Pageable withoutSort(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
    }

    @Override
    public Page<Live> loadByStatus(LiveStatus status, Pageable pageable) {
        return repository.findByStatus(status, pageable);
    }

    @Override
    public Page<Live> loadUpcoming(Instant cutoff, Pageable pageable) {
        return repository.findByStatusAndScheduledAtGreaterThanEqual(LiveStatus.SCHEDULED, cutoff, pageable);
    }

    @Override
    public List<Live> loadOverdueScheduled(Instant cutoff, int limit) {
        return repository.findByStatusAndScheduledAtLessThanOrderByScheduledAtAsc(
                LiveStatus.SCHEDULED, cutoff, Limit.of(limit));
    }

    @Override
    public Page<Live> loadByStatusAndCategory(LiveStatus status, UUID categoryId, Pageable pageable) {
        return repository.findByStatusAndCategoryId(status, categoryId, pageable);
    }

    @Override
    public Page<Live> loadUpcomingByCategory(UUID categoryId, Instant cutoff, Pageable pageable) {
        return repository.findByStatusAndCategoryIdAndScheduledAtGreaterThanEqual(
                LiveStatus.SCHEDULED, categoryId, cutoff, pageable);
    }

    @Override
    public List<Live> loadStaleLive(Instant cutoff) {
        return repository.findByStatusAndStreamEndedAtLessThanEqual(LiveStatus.LIVE, cutoff);
    }

    @Override
    public List<Live> loadStaleReconnecting(Instant cutoff) {
        return repository.findByStatusAndStreamEndedAtLessThanEqual(LiveStatus.RECONNECTING, cutoff);
    }

    @Override
    public List<CategoryLiveCount> countByStatusGroupedByCategory(LiveStatus status) {
        return toCategoryLiveCounts(repository.countByStatusGroupedByCategory(status));
    }

    @Override
    public List<CategoryLiveCount> countUpcomingGroupedByCategory(Instant cutoff) {
        return toCategoryLiveCounts(repository.countUpcomingGroupedByCategory(cutoff));
    }

    /** Maps {@code [categoryId, count]} rows, preserving the query's ordering. */
    private static List<CategoryLiveCount> toCategoryLiveCounts(List<Object[]> rows) {
        return rows.stream()
                .map(row -> new CategoryLiveCount((UUID) row[0], ((Number) row[1]).longValue()))
                .toList();
    }
}
