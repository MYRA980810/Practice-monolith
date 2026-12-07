package com.livecomerce.seller;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Implemented by {@code auth}: who the sellers are and how the directory should list them. */
public interface LoadSellerDirectoryIdentityPort {

    /**
     * @param displayName the shown name (alias, else first + last name), null when there is none
     * @param eligible    active seller with a complete profile
     */
    record SellerDirectoryIdentity(String displayName, String avatarUrl, String alias, String firstName,
                                   String lastName, boolean eligible, OffsetDateTime createdAt) {}

    /**
     * Empty when there is no user with that id or the user is not a SELLER. A fresh database read
     * (never a cached entity): it runs under the directory's per-seller lock.
     */
    Optional<SellerDirectoryIdentity> loadIdentity(UUID sellerId);

    /**
     * Keyset page of SELLER user ids in ascending uuid order, strictly after {@code afterId} (start
     * from {@code new UUID(0, 0)}). A page shorter than {@code limit} is the last one.
     */
    List<UUID> listSellerIds(UUID afterId, int limit);
}
