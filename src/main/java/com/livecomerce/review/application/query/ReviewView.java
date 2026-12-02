package com.livecomerce.review.application.query;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * @param overallRating        average of the four sub-ratings rounded to the nearest 0.5 (scale 1)
 * @param salesChannel         where the order was bought; null only if the order could not be found
 * @param purchasedInLiveTitle the live's title for LIVE purchases; null for STORE ones
 */
public record ReviewView(
        UUID orderId,
        UUID sellerId,
        UUID storeId,
        String buyerDisplayName,
        int descriptionAccuracyRating,
        int packagingConditionRating,
        int deliveryTimelinessRating,
        int sellerAttentionRating,
        BigDecimal rankingImpactScore,
        String comment,
        boolean anonymous,
        List<String> photoUrls,
        List<ProductRatingInfo> productRatings,
        OffsetDateTime createdAt,
        BigDecimal overallRating,
        SalesChannel salesChannel,
        String purchasedInLiveTitle
) {
    public record ProductRatingInfo(UUID productId, int rating) {}

    /** A copy with where the order was bought (resolved after the page itself was loaded). */
    public ReviewView withOrigin(SalesChannel salesChannel, String purchasedInLiveTitle) {
        return new ReviewView(orderId, sellerId, storeId, buyerDisplayName, descriptionAccuracyRating,
                packagingConditionRating, deliveryTimelinessRating, sellerAttentionRating, rankingImpactScore,
                comment, anonymous, photoUrls, productRatings, createdAt, overallRating,
                salesChannel, purchasedInLiveTitle);
    }
}
