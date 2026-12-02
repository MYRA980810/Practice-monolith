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
    public StoreFollowerCount getFollowerCount(UUID storeId) {
        return findOwnerId(storeId)
                .map(ownerId -> new StoreFollowerCount(ownerId, sellerFollowApi.countFollowers(ownerId)))
                .orElse(new StoreFollowerCount(null, 0L));
    }

    @Override
    public StoreFollowingStatus getFollowingStatus(UUID storeId, UUID userId) {
        return findOwnerId(storeId)
                .map(ownerId -> new StoreFollowingStatus(ownerId,
                        userId != null && sellerFollowApi.isFollowing(userId, ownerId)))
                .orElse(new StoreFollowingStatus(null, false));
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

    private Optional<UUID> findOwnerId(UUID storeId) {
        return loadStorePort.loadById(storeId).map(Store::getUserId);
    }
}
