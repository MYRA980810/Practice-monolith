package com.livecomerce.seller.infrastructure.persistence;

import com.livecomerce.seller.application.port.out.SellerDirectoryPort;
import com.livecomerce.seller.application.query.SellerDirectoryEntry;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class SellerDirectoryPersistenceAdapter implements SellerDirectoryPort {

    private final SellerDirectoryJpaRepository repository;

    @Override
    @Transactional
    public void upsertIdentity(Identity i) {
        repository.upsertIdentity(i.sellerId(), i.displayName(), i.avatarUrl(), i.searchText(),
                i.eligible(), i.createdAt());
    }

    @Override
    @Transactional
    public void upsertLive(UUID sellerId, UUID activeLiveId) {
        repository.upsertLive(sellerId, activeLiveId);
    }

    @Override
    @Transactional
    public void upsertRating(UUID sellerId, BigDecimal average, long count) {
        repository.upsertRating(sellerId, average, count);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<SellerDirectoryEntry> search(String normalizedQuery, Pageable pageable) {
        // The query fixes its own order; a client sort would be appended to it, so it is dropped.
        var unsorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        return repository.searchEligible(likePattern(normalizedQuery), unsorted)
                .map(r -> new SellerDirectoryEntry(r.getSellerId(), r.getDisplayName(), r.getAvatarUrl(),
                        r.getLiveId(), r.getAverageRating(), r.getReviewCount(), r.getSellerCreatedAt()));
    }

    /** Contains-match; %, _ and the escape character itself are literal in the user's term. */
    private static String likePattern(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isEmpty()) {
            return "%";
        }
        var escaped = normalizedQuery.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
