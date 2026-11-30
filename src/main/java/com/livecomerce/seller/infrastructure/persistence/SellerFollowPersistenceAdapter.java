package com.livecomerce.seller.infrastructure.persistence;

import com.livecomerce.seller.application.port.out.SellerFollowPort;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class SellerFollowPersistenceAdapter implements SellerFollowPort {

    private final SellerFollowJpaRepository repository;

    /**
     * INSERT ... ON CONFLICT DO NOTHING instead of save/saveAndFlush + catching the constraint
     * violation: a failed insert would mark the shared transaction rollback-only.
     */
    @Override
    @Transactional
    public boolean followIfAbsent(UUID followerId, UUID sellerId) {
        return repository.insertIfAbsent(followerId, sellerId) == 1;
    }

    @Override
    @Transactional
    public void unfollow(UUID followerId, UUID sellerId) {
        repository.deleteByFollowerIdAndSellerId(followerId, sellerId);
    }

    @Override
    public boolean isFollowing(UUID followerId, UUID sellerId) {
        return repository.existsByFollowerIdAndSellerId(followerId, sellerId);
    }

    @Override
    public long countFollowers(UUID sellerId) {
        return repository.countBySellerId(sellerId);
    }

    @Override
    public Map<UUID, Long> countFollowers(Collection<UUID> sellerIds) {
        if (sellerIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : repository.countBySellerIds(sellerIds)) {
            counts.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }

    @Override
    public List<UUID> loadFollowerIds(UUID sellerId) {
        return repository.findFollowerIds(sellerId);
    }

    @Override
    public Page<FollowRow> findFollowers(UUID sellerId, Pageable pageable) {
        return repository.findFollowers(sellerId, unsorted(pageable))
                .map(f -> new FollowRow(f.getFollowerId(), f.getCreatedAt()));
    }

    @Override
    public Page<FollowRow> findFollowed(UUID followerId, Pageable pageable) {
        return repository.findFollowed(followerId, unsorted(pageable))
                .map(f -> new FollowRow(f.getSellerId(), f.getCreatedAt()));
    }

    /** The queries fix their own order; a client sort would be appended to it, so it is dropped. */
    private static Pageable unsorted(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
    }
}
