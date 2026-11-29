package com.livecomerce.seller;

import java.util.Optional;
import java.util.UUID;

/** Implemented by {@code auth}: the seller's public identity. */
public interface LoadSellerIdentityPort {

    /** {@code displayName} and {@code avatarUrl} may be null when the user has none. */
    record SellerIdentity(String displayName, String avatarUrl) {}

    /**
     * Empty when there is no user with that id, or the user is not an active SELLER (buyers are
     * indistinguishable from unknown ids, so their existence is not leaked).
     */
    Optional<SellerIdentity> loadSeller(UUID sellerId);
}
