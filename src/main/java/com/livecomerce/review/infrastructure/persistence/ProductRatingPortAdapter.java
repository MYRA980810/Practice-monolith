package com.livecomerce.review.infrastructure.persistence;

import com.livecomerce.catalog.LoadProductRatingPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class ProductRatingPortAdapter implements LoadProductRatingPort {

    private final ProductRatingJpaRepository productRatingJpaRepository;

    @Override
    public Map<UUID, ProductRatingSummary> loadSummaries(Collection<UUID> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, ProductRatingSummary> summaries = new HashMap<>();
        for (var aggregate : productRatingJpaRepository.aggregateByProductIds(productIds)) {
            summaries.put(aggregate.id(), new ProductRatingSummary(aggregate.average(), aggregate.count()));
        }
        return summaries;
    }
}
