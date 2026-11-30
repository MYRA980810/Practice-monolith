package com.livecomerce.store.application;

import com.livecomerce.seller.SellerFollowApi;
import com.livecomerce.store.application.port.in.UnfollowStoreUseCase;
import com.livecomerce.store.application.port.out.LoadStorePort;
import com.livecomerce.store.domain.Store;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * Deprecated (one release): unfollowing a store unfollows its owner. Idempotent like before: an
 * unknown store is a no-op, and an inactive store can still be unfollowed.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class UnfollowStoreService implements UnfollowStoreUseCase {

    private final LoadStorePort   loadStorePort;
    private final SellerFollowApi sellerFollowApi;

    @Override
    public Optional<UUID> unfollow(UUID storeId, UUID userId) {
        var ownerId = loadStorePort.loadById(storeId).map(Store::getUserId);
        ownerId.ifPresent(owner -> sellerFollowApi.unfollow(userId, owner));
        return ownerId;
    }
}
