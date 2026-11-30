package com.livecomerce.seller;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Provided by {@code seller} (not implemented elsewhere): a buyer follows a seller account.
 * Used by {@code store} (deprecated store-follow endpoints and store follower counts) and by
 * {@code live} (live-started recipients). Both already depend on {@code seller}, so calling it
 * adds no new module dependency.
 */
public interface SellerFollowApi {

    /**
     * Idempotent: following an already-followed seller is a no-op.
     *
     * @throws RuntimeException SELLER_NOT_FOUND (404) when the seller does not exist or is not an
     *                          active seller; CANNOT_FOLLOW_SELF (422) when both ids are the same
     */
    void follow(UUID followerId, UUID sellerId);

    /** Idempotent: unfollowing a seller that is not followed (or unknown) is a no-op. */
    void unfollow(UUID followerId, UUID sellerId);

    boolean isFollowing(UUID followerId, UUID sellerId);

    long countFollowers(UUID sellerId);

    /** Sellers without followers are absent from the result. */
    Map<UUID, Long> countFollowers(Collection<UUID> sellerIds);

    /** Every follower of the seller, unordered. */
    List<UUID> loadFollowerIds(UUID sellerId);
}
