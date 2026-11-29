package com.livecomerce.review.infrastructure.persistence;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A store shows its owner's reputation: resolves each store to its owner (stores.user_id)
 * and returns that seller's rating aggregate, keyed by store. Two batched queries regardless
 * of how many stores are asked for (no N+1). Shared by the {@code store} and {@code analytics}
 * rating adapters, which only differ in the port they implement.
 */
@Component
@RequiredArgsConstructor
class StoreOwnerRatingQuery {

    record OwnerRating(double averageRankingImpactScore, long reviewCount) {}

    private final ReviewStoreOwnerRepository storeOwnerRepository;
    private final ReviewJpaRepository reviewJpaRepository;

    Map<UUID, OwnerRating> loadByStoreIds(Collection<UUID> storeIds) {
        if (storeIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, UUID> ownerByStore = new HashMap<>();
        for (Object[] row : storeOwnerRepository.findOwnerIdsByStoreIds(storeIds)) {
            ownerByStore.put((UUID) row[0], (UUID) row[1]);
        }
        if (ownerByStore.isEmpty()) {
            return Map.of();
        }

        Map<UUID, OwnerRating> ratingBySeller = new HashMap<>();
        for (Object[] row : reviewJpaRepository.aggregateBySellerIds(Set.copyOf(ownerByStore.values()))) {
            ratingBySeller.put((UUID) row[0], new OwnerRating(toDouble(row[1]), ((Number) row[2]).longValue()));
        }

        Map<UUID, OwnerRating> ratingByStore = new HashMap<>();
        ownerByStore.forEach((storeId, ownerId) -> {
            var rating = ratingBySeller.get(ownerId);
            if (rating != null) {
                ratingByStore.put(storeId, rating);
            }
        });
        return ratingByStore;
    }

    private static double toDouble(Object value) {
        if (value == null) return 0.0;
        if (value instanceof BigDecimal bd) return bd.doubleValue();
        return ((Number) value).doubleValue();
    }
}
