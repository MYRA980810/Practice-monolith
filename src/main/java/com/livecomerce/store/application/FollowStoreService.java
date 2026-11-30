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
 */
@Service
@RequiredArgsConstructor
@Transactional
public class FollowStoreService implements FollowStoreUseCase {

    private final LoadStorePort   loadStorePort;
    private final SellerFollowApi sellerFollowApi;

    @Override
    public void follow(UUID storeId, UUID userId) {
        var ownerId = loadStorePort.loadById(storeId)
                .filter(Store::isActive)
                .map(Store::getUserId)
                .orElseThrow(() -> new StoreNotFoundException(storeId.toString()));

        sellerFollowApi.follow(userId, ownerId);
    }
}
