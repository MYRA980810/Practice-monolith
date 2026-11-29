package com.livecomerce.review.infrastructure.persistence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StoreOwnerRatingQueryTest {

    @Mock ReviewStoreOwnerRepository storeOwnerRepository;
    @Mock ReviewJpaRepository reviewJpaRepository;

    @InjectMocks StoreOwnerRatingQuery query;

    @Test
    void loadByStoreIds_mapsEachStoreToItsOwnersSellerAggregate_inTwoBatchedQueries() {
        var storeA = UUID.randomUUID();
        var storeB = UUID.randomUUID();
        var ownerA = UUID.randomUUID();
        var ownerB = UUID.randomUUID();
        when(storeOwnerRepository.findOwnerIdsByStoreIds(Set.of(storeA, storeB)))
                .thenReturn(List.of(new Object[]{storeA, ownerA}, new Object[]{storeB, ownerB}));
        when(reviewJpaRepository.aggregateBySellerIds(Set.of(ownerA, ownerB)))
                .thenReturn(List.<Object[]>of(new Object[]{ownerA, new BigDecimal("4.30"), 7L}));

        var result = query.loadByStoreIds(Set.of(storeA, storeB));

        assertThat(result).containsOnlyKeys(storeA);
        assertThat(result.get(storeA).averageRankingImpactScore()).isEqualTo(4.30);
        assertThat(result.get(storeA).reviewCount()).isEqualTo(7L);
    }

    @Test
    void loadByStoreIds_whenNoStoreResolvesAnOwner_skipsTheAggregate() {
        var storeId = UUID.randomUUID();
        when(storeOwnerRepository.findOwnerIdsByStoreIds(Set.of(storeId))).thenReturn(List.of());

        assertThat(query.loadByStoreIds(Set.of(storeId))).isEmpty();
        verify(reviewJpaRepository, never()).aggregateBySellerIds(any());
    }

    @Test
    void loadByStoreIds_whenEmptyIds_returnsEmptyMapWithoutQuerying() {
        assertThat(query.loadByStoreIds(Set.of())).isEmpty();
        verifyNoInteractions(storeOwnerRepository, reviewJpaRepository);
    }
}
