package com.livecomerce.order.infrastructure.persistence;

import com.livecomerce.order.domain.BuyerServiceFeeFixtures;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderListFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/** The two-step page read of {@link OrderPersistenceAdapter}, without a database. */
@SuppressWarnings("unchecked")
@ExtendWith(MockitoExtension.class)
class OrderPersistenceAdapterSearchTest {

    @Mock OrderJpaRepository repository;

    @InjectMocks OrderPersistenceAdapter adapter;

    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final PageRequest PAGE =
            PageRequest.of(0, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));

    private static Order storeOrder() {
        return Order.openForStore(UUID.randomUUID(), SELLER_ID, UUID.randomUUID(), "MXN",
                BuyerServiceFeeFixtures.approved());
    }

    @Test
    void itemsAreReadInOneQuery_andThePageOrderIsKept() {
        var first = storeOrder();
        var second = storeOrder();
        when(repository.findAll(any(Specification.class), eq(PAGE)))
                .thenReturn(new PageImpl<>(List.of(first, second), PAGE, 2));
        when(repository.findAllWithItemsByIdIn(anyCollection())).thenReturn(List.of(second, first));

        var page = adapter.searchBySeller(SELLER_ID, OrderListFilter.none(), PAGE);

        assertThat(page.getContent()).containsExactly(first, second);
        assertThat(page.getTotalElements()).isEqualTo(2);
    }

    @Test
    void orderDeletedBetweenTheTwoQueries_isSkipped_notReturnedAsNull() {
        var kept = storeOrder();
        var deleted = storeOrder();
        when(repository.findAll(any(Specification.class), eq(PAGE)))
                .thenReturn(new PageImpl<>(List.of(kept, deleted), PAGE, 2));
        when(repository.findAllWithItemsByIdIn(anyCollection())).thenReturn(List.of(kept));

        var page = adapter.searchBySeller(SELLER_ID, OrderListFilter.none(), PAGE);

        assertThat(page.getContent()).containsExactly(kept).doesNotContainNull();
    }
}
