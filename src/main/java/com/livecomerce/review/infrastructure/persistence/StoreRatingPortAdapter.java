package com.livecomerce.review.infrastructure.persistence;

import com.livecomerce.store.LoadStoreRatingPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A store's rating is its owner's seller rating (see {@link StoreOwnerRatingQuery}). */
@Component
@RequiredArgsConstructor
class StoreRatingPortAdapter implements LoadStoreRatingPort {

    private final StoreOwnerRatingQuery storeOwnerRatingQuery;

    @Override
    public Map<UUID, StoreRatingSummary> loadSummaries(Collection<UUID> storeIds) {
        Map<UUID, StoreRatingSummary> summaries = new HashMap<>();
        storeOwnerRatingQuery.loadByStoreIds(storeIds).forEach((storeId, rating) ->
                summaries.put(storeId, new StoreRatingSummary(rating.averageRankingImpactScore(), rating.reviewCount())));
        return summaries;
    }
}
