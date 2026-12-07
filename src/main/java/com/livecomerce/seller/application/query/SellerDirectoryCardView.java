package com.livecomerce.seller.application.query;

import java.util.UUID;

/**
 * One card of the buyer's seller directory. {@code liveId} is null when the seller is not live,
 * {@code averageRating} when unrated (else rounded to 2 decimals). {@code followersCount} and
 * {@code store} are null when their source failed for this request; {@code store} is also null
 * when the seller has no publicly visible store.
 */
public record SellerDirectoryCardView(UUID sellerId, String displayName, String avatarUrl, Double averageRating,
                                      long reviewCount, Long followersCount, UUID liveId, StoreRef store) {

    public record StoreRef(String slug, String name) {}
}
