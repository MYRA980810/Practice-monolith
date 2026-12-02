package com.livecomerce.review.api;

import com.livecomerce.review.application.query.ReviewView;
import com.livecomerce.review.application.query.SalesChannel;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Public shape for {@code GET /api/sellers/{sellerId}/reviews} and its compatibility alias
 * {@code GET /api/stores/{storeId}/reviews} (both {@code permitAll}). Reviews belong to the
 * seller; {@code storeId} is informational and null for orders of a store-less seller.
 * Deliberately omits {@code orderId}: it is not needed for display and, unlike
 * {@code buyerDisplayName}, was never masked for anonymous reviews — leaking it here
 * let anyone read a real orderId off a public review and use it to deanonymize the
 * buyer via {@code GET /api/orders/{id}}. Keep {@code orderId} in the internal
 * {@link ReviewView} (used server-side); cut it only from this outward-facing DTO.
 */
public record SellerReviewResponse(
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
        List<ReviewView.ProductRatingInfo> productRatings,
        OffsetDateTime createdAt,
        BigDecimal overallRating,
        SalesChannel salesChannel,
        String purchasedInLiveTitle
) {
    public static SellerReviewResponse from(ReviewView view) {
        return new SellerReviewResponse(
                view.sellerId(),
                view.storeId(),
                view.buyerDisplayName(),
                view.descriptionAccuracyRating(),
                view.packagingConditionRating(),
                view.deliveryTimelinessRating(),
                view.sellerAttentionRating(),
                view.rankingImpactScore(),
                view.comment(),
                view.anonymous(),
                view.photoUrls(),
                view.productRatings(),
                view.createdAt(),
                view.overallRating(),
                view.salesChannel(),
                view.purchasedInLiveTitle()
        );
    }
}
