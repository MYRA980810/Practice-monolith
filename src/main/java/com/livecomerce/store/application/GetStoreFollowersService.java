package com.livecomerce.store.application;

import com.livecomerce.seller.SellerFollowApi;
import com.livecomerce.store.application.port.in.GetStoreFollowersUseCase;
import com.livecomerce.store.application.port.out.LoadStorePort;
import com.livecomerce.store.domain.Store;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Buyers follow the seller account, so a store's follower numbers are its owner's. Unknown stores
 * keep the old answers (0 followers, not following).
 * <p>
 * Not {@code @Transactional}: plain reads, and the batch is also called by the ranking job, which
 * isolates each loader's failure.
 */
@Service
@RequiredArgsConstructor
public class GetStoreFollowersService implements GetStoreFollowersUseCase {

    private final LoadStorePort   loadStorePort;
    private final SellerFollowApi sellerFollowApi;

    @Override
    public long getFollowerCount(UUID storeId) {
        return findOwnerId(storeId).map(sellerFollowApi::countFollowers).orElse(0L);
    }

    @Override
    public boolean isFollowing(UUID storeId, UUID userId) {
        return findOwnerId(storeId).map(ownerId -> sellerFollowApi.isFollowing(userId, ownerId)).orElse(false);
    }

    @Override
    public Map<UUID, Long> getFollowerCounts(Collection<UUID> storeIds) {
        if (storeIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, UUID> ownerByStore = new HashMap<>();
        for (Store store : loadStorePort.loadByIds(storeIds)) {
            ownerByStore.put(store.getId(), store.getUserId());
        }
        var countsByOwner = sellerFollowApi.countFollowers(new HashSet<>(ownerByStore.values()));
        Map<UUID, Long> counts = new HashMap<>();
        ownerByStore.forEach((storeId, ownerId) -> {
            var count = countsByOwner.get(ownerId);
            if (count != null) {
                counts.put(storeId, count);
            }
        });
        return counts;
    }

    @Override
    public Optional<UUID> findOwnerId(UUID storeId) {
        return loadStorePort.loadById(storeId).map(Store::getUserId);
    }
}
