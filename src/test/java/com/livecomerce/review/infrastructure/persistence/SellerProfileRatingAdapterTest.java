package com.livecomerce.review.infrastructure.persistence;

import com.livecomerce.seller.LoadSellerRatingPort.SellerRating;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SellerProfileRatingAdapterTest {

    private static final UUID SELLER_ID = UUID.randomUUID();

    @Mock ReviewJpaRepository reviewJpaRepository;

    @InjectMocks SellerProfileRatingAdapter adapter;

    @Test
    void loadRating_returnsTheSellersAggregate() {
        when(reviewJpaRepository.aggregateBySellerIds(Set.of(SELLER_ID)))
                .thenReturn(List.of(new RatingAggregate(SELLER_ID, 4.25, 8L)));

        assertThat(adapter.loadRating(SELLER_ID)).contains(new SellerRating(4.25, 8));
    }

    @Test
    void loadRating_withoutReviews_isEmpty() {
        when(reviewJpaRepository.aggregateBySellerIds(Set.of(SELLER_ID))).thenReturn(List.of());

        assertThat(adapter.loadRating(SELLER_ID)).isEmpty();
    }

    @Test
    void loadStarBreakdown_mapsEachBucketToItsCount() {
        when(reviewJpaRepository.countByStarBucket(SELLER_ID))
                .thenReturn(List.of(new Object[]{5, 7L}, new Object[]{3, 1L}));

        assertThat(adapter.loadStarBreakdown(SELLER_ID)).isEqualTo(Map.of(5, 7L, 3, 1L));
    }
}
