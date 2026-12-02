package com.livecomerce.seller;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Implemented by {@code review}: the per-seller rating aggregate. */
public interface LoadSellerRatingPort {

    record SellerRating(double averageRating, long reviewCount) {}

    /** Empty when the seller has no reviews. */
    Optional<SellerRating> loadRating(UUID sellerId);

    /**
     * How many of the seller's reviews fall in each star bucket (1..5): a review's overall rating
     * (average of its four sub-ratings rounded to the nearest 0.5) rounded HALF_UP to an integer.
     * One query; buckets without reviews are absent.
     */
    Map<Integer, Long> loadStarBreakdown(UUID sellerId);
}
