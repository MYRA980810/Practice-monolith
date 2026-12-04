package com.livecomerce.store.api;

import com.livecomerce.store.LoadStoreRatingPort.StoreRatingSummary;
import com.livecomerce.store.domain.Store;

import java.util.UUID;

/**
 * A store card (listing) and the public store page ({@code GET /api/stores/{slug}}).
 * {@code openForSales} is false while the store is temporarily closed (the store page answers 404
 * for suspended and deactivated stores); {@code temporarilyClosed} tells the temporary closure apart.
 * {@code ownerId} is the user id of the seller who owns the store.
 */
public record StoreCardResponse(
        UUID id,
        String name,
        String slug,
        String description,
        String logoUrl,
        double averageRating,
        long reviewCount,
        Integer rankingPosition,
        long followerCount,
        boolean liveNow,
        StoreCategoryResponse category,
        boolean openForSales,
        boolean temporarilyClosed,
        UUID ownerId
) {
    public static StoreCardResponse from(Store store, StoreRatingSummary rating, Integer rankingPosition,
                                         Long followerCount, boolean liveNow, StoreCategoryResponse category) {
        return new StoreCardResponse(
                store.getId(),
                store.getName(),
                store.getSlug(),
                store.getDescription(),
                store.getLogoUrl(),
                rating != null ? rating.averageRating() : 0.0,
                rating != null ? rating.reviewCount() : 0L,
                rankingPosition,
                followerCount != null ? followerCount : 0L,
                liveNow,
                category,
                store.isOpenForSales(),
                store.isTemporarilyClosed(),
                store.getUserId()
        );
    }
}
