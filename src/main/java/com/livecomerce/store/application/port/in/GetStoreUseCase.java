package com.livecomerce.store.application.port.in;

import com.livecomerce.store.domain.Store;

import java.util.UUID;

public interface GetStoreUseCase {

    Store getByUserId(UUID userId);

    /**
     * The public store page: a temporarily closed (or deactivated) store is returned with its state;
     * a suspended one is not.
     *
     * @throws com.livecomerce.store.application.StoreNotFoundException unknown slug, or suspended store
     */
    Store getBySlug(String slug);

    Store getById(UUID storeId);

    UUID getStoreIdByUserId(UUID userId);
}
