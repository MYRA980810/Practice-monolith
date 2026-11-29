package com.livecomerce.review.infrastructure.persistence;

import com.livecomerce.analytics.LoadStoreRatingPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Separate copy of the store-rating aggregate, dedicated to {@code analytics}'s
 * ranking job. {@code analytics}'s declared {@code allowedDependencies} only
 * permits {@code store::in}, not {@code store}'s root package — so it cannot
 * use {@code com.livecomerce.store.LoadStoreRatingPort} directly and needs its
 * own copy of the interface (implemented here, same query underneath: a store is
 * ranked by its owner's seller rating, see {@link StoreOwnerRatingQuery}).
 */
@Component
@RequiredArgsConstructor
class StoreRatingForRankingAdapter implements LoadStoreRatingPort {

    private final StoreOwnerRatingQuery storeOwnerRatingQuery;

    @Override
    public Map<UUID, StoreRatingSummary> loadSummaries(Collection<UUID> storeIds) {
        Map<UUID, StoreRatingSummary> summaries = new HashMap<>();
        storeOwnerRatingQuery.loadByStoreIds(storeIds).forEach((storeId, rating) ->
                summaries.put(storeId, new StoreRatingSummary(rating.averageRankingImpactScore(), rating.reviewCount())));
        return summaries;
    }
}
