package com.livecomerce.store.application;

import com.livecomerce.seller.SellerFollowApi;
import com.livecomerce.store.application.port.in.FollowStoreUseCase;
import com.livecomerce.store.application.port.out.LoadStorePort;
import com.livecomerce.store.domain.Store;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Deprecated (one release): buyers follow the seller account. Following an active store follows
 * its owner; nothing is written to store_followers any more.
 * <p>
 * Keeps the old error contract: only an unknown or inactive store is a 404. The old endpoint
 * never looked at the owner, so an owner who is not an active SELLER, or a user following their
 * own store, is a silent no-op (204) rather than the new endpoint's 404 / 422.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class FollowStoreService implements FollowStoreUseCase {

    private final LoadStorePort   loadStorePort;
    private final SellerFollowApi sellerFollowApi;

    @Override
    public UUID follow(UUID storeId, UUID userId) {
        var ownerId = loadStorePort.loadById(storeId)
                .filter(Store::isActive)
                .map(Store::getUserId)
                .orElseThrow(() -> new StoreNotFoundException(storeId.toString()));

        sellerFollowApi.tryFollow(userId, ownerId);
        return ownerId;
    }
}
