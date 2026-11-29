package com.livecomerce.review.infrastructure.persistence;

import com.livecomerce.seller.LoadSellerRatingPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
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
                .map(row -> new SellerRating(toDouble(row[1]), ((Number) row[2]).longValue()));
    }

    private static double toDouble(Object value) {
        if (value instanceof BigDecimal bd) return bd.doubleValue();
        return ((Number) value).doubleValue();
    }
}
