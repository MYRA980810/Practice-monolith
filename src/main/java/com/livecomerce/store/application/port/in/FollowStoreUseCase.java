package com.livecomerce.store.application.port.in;

import java.util.UUID;

/** Deprecated store follow: follows the store owner's seller account. */
public interface FollowStoreUseCase {

    /**
     * @return the store owner (the seller now followed, unless not followable: see the service)
     * @throws com.livecomerce.store.application.StoreNotFoundException unknown or inactive store
     */
    UUID follow(UUID storeId, UUID userId);
}
