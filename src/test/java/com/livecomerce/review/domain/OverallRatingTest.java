package com.livecomerce.review.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OverallRatingTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "3.25,  3.5",
            "3.75,  4.0",
            "3.125, 3.0",
            "3.0,   3.0",
            "3.5,   3.5",
            "4.24,  4.0",
            "4.26,  4.5",
            "1.0,   1.0",
            "5.0,   5.0",
    })
    void toNearestHalf_roundsTheDoubledValueHalfUp(String value, String expected) {
        assertThat(OverallRating.toNearestHalf(new BigDecimal(value))).isEqualTo(new BigDecimal(expected));
    }

    @ParameterizedTest(name = "{0},{1},{2},{3} -> {4}")
    @CsvSource({
            "5, 5, 5, 5, 5.0",
            "5, 4, 5, 5, 5.0",  // 4.75 -> 5.0
            "4, 3, 3, 3, 3.5",  // 3.25 -> 3.5
            "4, 4, 4, 3, 4.0",  // 3.75 -> 4.0
            "4, 4, 3, 3, 3.5",  // 3.5 stays
            "1, 1, 1, 1, 1.0",
            "2, 1, 1, 1, 1.5",  // 1.25 -> 1.5
    })
    void of_isTheAverageOfTheFourSubRatingsRoundedToTheNearestHalf(int a, int b, int c, int d, String expected) {
        assertThat(OverallRating.of(a, b, c, d)).isEqualTo(new BigDecimal(expected));
    }

    @ParameterizedTest(name = "{0} -> {1} stars")
    @CsvSource({
            "4.5, 5",
            "2.5, 3",
            "1.0, 1",
            "1.5, 2",
            "4.0, 4",
            "5.0, 5",
    })
    void starBucket_roundsTheOverallRatingHalfUpToAnInteger(String overall, int stars) {
        assertThat(OverallRating.starBucket(new BigDecimal(overall))).isEqualTo(stars);
    }

    @Test
    void review_exposesItsOverallRating() {
        var review = Review.create(UUID.randomUUID(), UUID.randomUUID(), null, UUID.randomUUID(),
                4, 3, 3, 3, null, false);

        assertThat(review.overallRating()).isEqualTo(new BigDecimal("3.5"));
    }
}
