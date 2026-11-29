package com.livecomerce.store.infrastructure.persistence;

import com.livecomerce.seller.LoadSellerStorePort;
import com.livecomerce.store.application.port.out.LoadStorePort;
import com.livecomerce.store.domain.Store;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * The seller's store for the public profile, only when {@link Store#isOpenForSales()}. That is
 * stricter than the public listing filter (active and not temporarily closed) because it also
 * hides suspended stores: the profile never links to a store the listing hides, nor to one under
 * moderation.
 */
@Component
@RequiredArgsConstructor
class SellerProfileStoreAdapter implements LoadSellerStorePort {

    private final LoadStorePort loadStorePort;

    @Override
    public Optional<SellerStore> loadStoreOpenForSales(UUID sellerId) {
        return loadStorePort.loadByUserId(sellerId)
                .filter(Store::isOpenForSales)
                .map(store -> new SellerStore(store.getSlug(), store.getName()));
    }
}
