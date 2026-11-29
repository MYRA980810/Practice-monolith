package com.livecomerce.review.infrastructure.persistence;

import com.livecomerce.review.infrastructure.persistence.StoreOwnerRatingQuery.OwnerRating;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StoreRatingPortAdapterTest {

    @Mock StoreOwnerRatingQuery storeOwnerRatingQuery;

    @InjectMocks StoreRatingPortAdapter adapter;

    @Test
    void loadSummaries_exposesTheStoreOwnersSellerRating() {
        var storeId = UUID.randomUUID();
        when(storeOwnerRatingQuery.loadByStoreIds(Set.of(storeId)))
                .thenReturn(Map.of(storeId, new OwnerRating(4.30, 7L)));

        var result = adapter.loadSummaries(Set.of(storeId));

        assertThat(result.get(storeId).averageRating()).isEqualTo(4.30);
        assertThat(result.get(storeId).reviewCount()).isEqualTo(7L);
    }

    @Test
    void loadSummaries_whenOwnerHasNoReviews_isAbsentFromResult() {
        var storeId = UUID.randomUUID();
        when(storeOwnerRatingQuery.loadByStoreIds(Set.of(storeId))).thenReturn(Map.of());

        var result = adapter.loadSummaries(Set.of(storeId));

        assertThat(result).doesNotContainKey(storeId);
    }
}
