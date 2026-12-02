package com.livecomerce.review.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The single rating a review shows: the plain average of its four sub-ratings, rounded to the
 * nearest 0.5. Rounding rule: {@code round(avg * 2, HALF_UP) / 2}, so a value exactly between two
 * halves goes up (3.25 → 3.5, 3.75 → 4.0) and anything below the midpoint goes down (3.125 → 3.0).
 * Always returned with scale 1 (e.g. {@code 4.0}).
 * <p>
 * Distinct from {@link RankingWeights}' weighted score, which only drives the store ranking.
 * The profile's star breakdown buckets each review by {@link #starBucket}; its SQL twin lives in
 * {@code ReviewJpaRepository.countByStarBucket} and must keep the same rule.
 */
public final class OverallRating {

    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private OverallRating() {}

    public static BigDecimal of(int descriptionAccuracy, int packagingCondition,
                                int deliveryTimeliness, int sellerAttention) {
        var sum = descriptionAccuracy + packagingCondition + deliveryTimeliness + sellerAttention;
        // A sum of four integers divided by 4 is exact with scale 2.
        return toNearestHalf(BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(4), 2, RoundingMode.UNNECESSARY));
    }

    static BigDecimal toNearestHalf(BigDecimal value) {
        return value.multiply(TWO)
                .setScale(0, RoundingMode.HALF_UP)
                .divide(TWO, 1, RoundingMode.UNNECESSARY);
    }

    /** The 1..5 star bucket of an overall rating: rounded HALF_UP to an integer (4.5 → 5, 2.5 → 3). */
    public static int starBucket(BigDecimal overallRating) {
        return overallRating.setScale(0, RoundingMode.HALF_UP).intValueExact();
    }
}
