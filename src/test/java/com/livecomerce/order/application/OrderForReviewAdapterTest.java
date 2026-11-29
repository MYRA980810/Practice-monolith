package com.livecomerce.order.application;

import com.livecomerce.order.domain.BuyerServiceFeeFixtures;
import com.livecomerce.order.application.port.out.LoadOrderPort;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderItemType;
import com.livecomerce.order.domain.SalesChannel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderForReviewAdapterTest {

    @Mock LoadOrderPort loadOrderPort;

    @InjectMocks OrderForReviewAdapter adapter;

    private static final UUID BUYER_ID  = UUID.randomUUID();
    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID STORE_ID  = UUID.randomUUID();
    private static final UUID LIVE_ID   = UUID.randomUUID();

    @Test
    void loadForReview_liveOrder_carriesTheSellerAndLiveChannel() {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, null, "MXN");
        order.addItem(UUID.randomUUID(), UUID.randomUUID(), "Playera", new BigDecimal("100"), "MXN", 1, 10, OrderItemType.PRODUCT);
        when(loadOrderPort.loadById(order.getId())).thenReturn(Optional.of(order));

        var result = adapter.loadForReview(order.getId()).orElseThrow();

        assertThat(result.sellerId()).isEqualTo(SELLER_ID);
        assertThat(result.salesChannel()).isEqualTo(SalesChannel.LIVE);
        assertThat(result.storeId()).isNull();
        assertThat(result.items()).hasSize(1);
    }

    @Test
    void loadForReview_storeOrder_carriesTheStoreOwnerAndStoreChannel() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        when(loadOrderPort.loadById(order.getId())).thenReturn(Optional.of(order));

        var result = adapter.loadForReview(order.getId()).orElseThrow();

        assertThat(result.sellerId()).isEqualTo(SELLER_ID);
        assertThat(result.salesChannel()).isEqualTo(SalesChannel.STORE);
        assertThat(result.storeId()).isEqualTo(STORE_ID);
        assertThat(result.delivered()).isFalse();
    }
}
