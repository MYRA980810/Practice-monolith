package com.livecomerce.store.infrastructure.persistence;

import com.livecomerce.live.LoadSellerStoreIdPort;
import com.livecomerce.live.LoadStoreOwnerPort;
import com.livecomerce.order.LoadStoreSellerPort;
import com.livecomerce.store.application.port.out.LoadStorePort;
import com.livecomerce.store.domain.Store;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Store ↔ owner resolution for the {@code live} module (both directions) and the
 * {@code order} module (store → seller of a STORE order, only while the store is open for sales).
 */
@Component
@RequiredArgsConstructor
class StoreOwnerAdapter implements LoadStoreOwnerPort, LoadSellerStoreIdPort, LoadStoreSellerPort {

    private final LoadStorePort loadStorePort;

    @Override
    public Optional<UUID> loadOwnerId(UUID storeId) {
        return loadStorePort.loadById(storeId).map(Store::getUserId);
    }

    @Override
    public Optional<UUID> findSellerIdOfOpenStore(UUID storeId) {
        return loadStorePort.loadById(storeId)
                .filter(Store::isOpenForSales)
                .map(Store::getUserId);
    }

    @Override
    public Optional<UUID> findOpenStoreIdBySellerId(UUID sellerId) {
        return loadStorePort.loadByUserId(sellerId)
                .filter(Store::isOpenForSales)
                .map(Store::getId);
    }
}
