package com.livecomerce.seller.application.port.out;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface SellerFollowPort {

    /** One row of a follow list: the other party of the follow and when it started. */
    record FollowRow(UUID userId, OffsetDateTime followedAt) {}

    /** Race-safe and idempotent; returns true only when a new follow was stored. */
    boolean followIfAbsent(UUID followerId, UUID sellerId);

    void unfollow(UUID followerId, UUID sellerId);

    boolean isFollowing(UUID followerId, UUID sellerId);

    long countFollowers(UUID sellerId);

    Map<UUID, Long> countFollowers(Collection<UUID> sellerIds);

    List<UUID> loadFollowerIds(UUID sellerId);

    /** The seller's followers ({@code userId} = follower), newest first; the client sort is ignored. */
    Page<FollowRow> findFollowers(UUID sellerId, Pageable pageable);

    /** The sellers a user follows ({@code userId} = seller), newest first; the client sort is ignored. */
    Page<FollowRow> findFollowed(UUID followerId, Pageable pageable);
}
