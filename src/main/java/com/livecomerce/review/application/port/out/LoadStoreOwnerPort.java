package com.livecomerce.review.application.port.out;

import java.util.Optional;
import java.util.UUID;

/** Resolves a store to its owner, the seller whose reviews the store shows. */
public interface LoadStoreOwnerPort {

    Optional<UUID> loadOwnerId(UUID storeId);
}
