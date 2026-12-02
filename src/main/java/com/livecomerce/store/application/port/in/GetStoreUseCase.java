package com.livecomerce.store.application.port.in;

import com.livecomerce.store.domain.Store;

import java.util.UUID;

public interface GetStoreUseCase {

    Store getByUserId(UUID userId);

    /**
     * The public store page: a temporarily closed store is returned with its state.
     *
     * @throws com.livecomerce.store.application.StoreNotFoundException    unknown slug
     * @throws com.livecomerce.store.application.StoreSuspendedException   suspended (wins over deactivated)
     * @throws com.livecomerce.store.application.StoreDeactivatedException deactivated by its seller
     */
    Store getBySlug(String slug);

    Store getById(UUID storeId);

    UUID getStoreIdByUserId(UUID userId);
}
