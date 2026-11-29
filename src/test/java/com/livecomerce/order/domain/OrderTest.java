package com.livecomerce.order.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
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
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN");

        assertThat(order.getSellerId()).isEqualTo(SELLER_ID);
        assertThat(order.getSalesChannel()).isEqualTo(SalesChannel.STORE);
        assertThat(order.getStoreId()).isEqualTo(STORE_ID);
        assertThat(order.getLiveSessionId()).isNull();
    }

    @Test
    void openForStore_withoutStore_isRejected() {
        assertThatThrownBy(() -> Order.openForStore(BUYER_ID, SELLER_ID, null, "MXN"))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void openForStore_withoutSeller_isRejected() {
        assertThatThrownBy(() -> Order.openForStore(BUYER_ID, null, STORE_ID, "MXN"))
                .isInstanceOf(NullPointerException.class);
    }

    // --- paid timestamp and commission freeze ---

    @Test
    void finalizeWithPaidItems_stampsWhenTheOrderBecamePaid() {
        var before = OffsetDateTime.now();
        var order = paidLiveOrder("100.00");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(order.getPaidAt()).isNotNull().isAfterOrEqualTo(before);
    }

    @Test
    void finalizeWithoutPaidItems_cancelsWithoutPaidTimestamp() {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");
        order.addItem(UUID.randomUUID(), null, "Reservado", new BigDecimal("100.00"), "MXN", 1, 10, OrderItemType.PRODUCT);

        order.finalizeWith("Calle 1");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getPaidAt()).isNull();
    }

    @Test
    void paidSubtotal_countsOnlyPaidItems_withoutShipping() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN");
        var paid = order.addItem(UUID.randomUUID(), null, "A", new BigDecimal("150.50"), "MXN", 2, 10, OrderItemType.PRODUCT);
        order.addItem(UUID.randomUUID(), null, "B (never paid)", new BigDecimal("999.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.confirmItemPayment(paid.getId());
        order.finalizeWith("Calle 1");

        assertThat(order.paidSubtotal()).isEqualByComparingTo("301.00");
    }

    @Test
    void paidSubtotal_neverCountsAShippingItem() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN");
        var product  = order.addItem(UUID.randomUUID(), UUID.randomUUID(), "A", new BigDecimal("100.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        var shipping = order.addItem(null, null, "Envío", new BigDecimal("99.00"), "MXN", 1, 10, OrderItemType.SHIPPING);
        order.confirmItemPayment(product.getId());
        order.confirmItemPayment(shipping.getId());
        order.finalizeWith("Calle 1");

        assertThat(order.paidSubtotal()).isEqualByComparingTo("100.00");
        order.freezeCommission(new BigDecimal("0.075"));
        assertThat(order.getCommissionAmount()).isEqualByComparingTo("7.50");
    }

    @Test
    void freezeCommission_storesTheRateAndTheSubtotalTimesRate_roundedHalfUp() {
        var order = paidLiveOrder("333.33");

        boolean frozen = order.freezeCommission(new BigDecimal("0.015"));

        assertThat(frozen).isTrue();
        assertThat(order.getCommissionRate()).isEqualByComparingTo("0.015");
        // 333.33 x 0.015 = 4.99995 -> 5.00
        assertThat(order.getCommissionAmount()).isEqualByComparingTo("5.00");
        assertThat(order.getCommissionAmount().scale()).isEqualTo(2);
    }

    @Test
    void freezeCommission_roundsHalfUpAtTheCent() {
        var order = paidLiveOrder("100.10");

        order.freezeCommission(new BigDecimal("0.075"));

        // 100.10 x 0.075 = 7.5075 -> 7.51
        assertThat(order.getCommissionAmount()).isEqualByComparingTo("7.51");
    }

    @Test
    void freezeCommission_isFrozenOnce_neverRecomputed() {
        var order = paidLiveOrder("1000.00");
        order.freezeCommission(new BigDecimal("0.08"));

        boolean frozenAgain = order.freezeCommission(new BigDecimal("0.05"));

        assertThat(frozenAgain).isFalse();
        assertThat(order.getCommissionRate()).isEqualByComparingTo("0.08");
        assertThat(order.getCommissionAmount()).isEqualByComparingTo("80.00");
    }

    @Test
    void freezeCommission_staysFrozenAfterShippingAndDelivery() {
        var order = paidLiveOrder("1000.00");
        order.freezeCommission(new BigDecimal("0.08"));
        order.markShipped("TRACK-1");
        order.markDelivered();

        assertThat(order.freezeCommission(new BigDecimal("0.05"))).isFalse();
        assertThat(order.getCommissionRate()).isEqualByComparingTo("0.08");
    }

    @Test
    void freezeCommission_onANotPaidOrder_isRejected() {
        var open = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");

        assertThatThrownBy(() -> open.freezeCommission(new BigDecimal("0.08")))
                .isInstanceOf(IllegalStateException.class);
        assertThat(open.getCommissionRate()).isNull();
        assertThat(open.getCommissionAmount()).isNull();
    }

    private static Order paidLiveOrder(String unitPrice) {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");
        var item = order.addItem(UUID.randomUUID(), null, "Playera", new BigDecimal(unitPrice), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.confirmItemPayment(item.getId());
        order.finalizeWith("Calle 1");
        return order;
    }
}
