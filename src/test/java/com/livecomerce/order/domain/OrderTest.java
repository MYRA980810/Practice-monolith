package com.livecomerce.order.domain;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderTest {

    private static final UUID BUYER_ID  = UUID.randomUUID();
    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID STORE_ID  = UUID.randomUUID();
    private static final UUID LIVE_ID   = UUID.randomUUID();

    @Test
    void openForLive_carriesTheLiveSellerAndLiveChannel() {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");

        assertThat(order.getSellerId()).isEqualTo(SELLER_ID);
        assertThat(order.getSalesChannel()).isEqualTo(SalesChannel.LIVE);
        assertThat(order.getLiveSessionId()).isEqualTo(LIVE_ID);
        assertThat(order.getStoreId()).isEqualTo(STORE_ID);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.OPEN);
    }

    @Test
    void openForLive_storeLessSeller_hasNullStoreId() {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, null, "MXN");

        assertThat(order.getStoreId()).isNull();
        assertThat(order.getSellerId()).isEqualTo(SELLER_ID);
    }

    @Test
    void openForLive_withoutSeller_isRejected() {
        assertThatThrownBy(() -> Order.openForLive(BUYER_ID, null, LIVE_ID, STORE_ID, "MXN"))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void openForLive_withoutLive_isRejected() {
        assertThatThrownBy(() -> Order.openForLive(BUYER_ID, SELLER_ID, null, STORE_ID, "MXN"))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void openForStore_carriesTheStoreOwnerAndStoreChannel() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, null, "MXN");

        assertThat(order.getSellerId()).isEqualTo(SELLER_ID);
        assertThat(order.getSalesChannel()).isEqualTo(SalesChannel.STORE);
        assertThat(order.getStoreId()).isEqualTo(STORE_ID);
        assertThat(order.getLiveSessionId()).isNull();
    }

    @Test
    void openForStore_withoutStore_isRejected() {
        assertThatThrownBy(() -> Order.openForStore(BUYER_ID, SELLER_ID, null, null, "MXN"))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void openForStore_withoutSeller_isRejected() {
        assertThatThrownBy(() -> Order.openForStore(BUYER_ID, null, STORE_ID, null, "MXN"))
                .isInstanceOf(NullPointerException.class);
    }
}
