package com.livecomerce.store.infrastructure.persistence;

import com.livecomerce.seller.LoadSellerStorePort;
import com.livecomerce.store.application.port.out.LoadStorePort;
import com.livecomerce.store.domain.Store;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * The seller's store for the public profile: shown while it is active and not suspended (a store
 * under moderation is never linked), with {@link Store#isOpenForSales()} telling a temporarily
 * closed store apart. Same visibility as {@code GET /api/stores/{slug}}, which answers 404 for a
 * suspended or deactivated store.
 */
@Component
@RequiredArgsConstructor
class SellerProfileStoreAdapter implements LoadSellerStorePort {

    private final LoadStorePort loadStorePort;

    @Override
    public Optional<SellerStore> loadPublicStore(UUID sellerId) {
        return loadStorePort.loadByUserId(sellerId)
                .filter(store -> store.isActive() && !store.isSuspended())
                .map(store -> new SellerStore(store.getSlug(), store.getName(), store.isOpenForSales()));
    }
}
