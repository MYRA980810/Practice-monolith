package com.livecomerce.review.infrastructure.persistence;

import com.livecomerce.seller.LoadSellerRatingPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The seller's rating for the public profile: same aggregate as a store shows for its owner. */
@Component
@RequiredArgsConstructor
class SellerProfileRatingAdapter implements LoadSellerRatingPort {

    private final ReviewJpaRepository reviewJpaRepository;

    @Override
    public Optional<SellerRating> loadRating(UUID sellerId) {
        return reviewJpaRepository.aggregateBySellerIds(Set.of(sellerId)).stream()
                .findFirst()
                .map(aggregate -> new SellerRating(aggregate.average(), aggregate.count()));
    }

    @Override
    public Map<Integer, Long> loadStarBreakdown(UUID sellerId) {
        Map<Integer, Long> breakdown = new HashMap<>();
        for (Object[] row : reviewJpaRepository.countByStarBucket(sellerId)) {
            breakdown.put(((Number) row[0]).intValue(), ((Number) row[1]).longValue());
        }
        return breakdown;
    }
}
