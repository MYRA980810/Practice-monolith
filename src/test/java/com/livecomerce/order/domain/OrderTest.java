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
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());

        assertThat(order.getSellerId()).isEqualTo(SELLER_ID);
        assertThat(order.getSalesChannel()).isEqualTo(SalesChannel.STORE);
        assertThat(order.getStoreId()).isEqualTo(STORE_ID);
        assertThat(order.getLiveSessionId()).isNull();
    }

    @Test
    void openForStore_withoutStore_isRejected() {
        assertThatThrownBy(() -> Order.openForStore(BUYER_ID, SELLER_ID, null, "MXN", BuyerServiceFeeFixtures.approved()))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void openForStore_withoutSeller_isRejected() {
        assertThatThrownBy(() -> Order.openForStore(BUYER_ID, null, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved()))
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
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        var paid = order.addItem(UUID.randomUUID(), null, "A", new BigDecimal("150.50"), "MXN", 2, 10, OrderItemType.PRODUCT);
        order.addItem(UUID.randomUUID(), null, "B (never paid)", new BigDecimal("999.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.confirmItemPayment(paid.getId());
        order.finalizeWith("Calle 1");

        assertThat(order.paidSubtotal()).isEqualByComparingTo("301.00");
    }

    @Test
    void paidSubtotal_neverCountsAShippingItem() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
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

    // --- Buyer service fee (STORE only, never part of GMV or the commission base) ---

    @Test
    void openForStore_chargesTheBuyerTheStoreServiceFee() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());

        assertThat(order.getBuyerServiceFee()).isEqualByComparingTo("2.00");
    }

    @Test
    void openForLive_neverChargesAServiceFee() {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");

        assertThat(order.getBuyerServiceFee()).isEqualByComparingTo("0.00");
    }

    @Test
    void openForStore_withoutFeePolicy_isRejected() {
        assertThatThrownBy(() -> Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void total_ofAStoreOrder_isItsItemsPlusTheServiceFee() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        order.addItem(UUID.randomUUID(), null, "A", new BigDecimal("100.00"), "MXN", 2, 10, OrderItemType.PRODUCT);
        order.addItem(null, null, "Envío", new BigDecimal("99.00"), "MXN", 1, 10, OrderItemType.SHIPPING);

        assertThat(order.total()).isEqualByComparingTo("301.00");
    }

    @Test
    void total_ofALiveOrder_isOnlyItsItems() {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");
        order.addItem(UUID.randomUUID(), null, "A", new BigDecimal("100.00"), "MXN", 1, 10, OrderItemType.PRODUCT);

        assertThat(order.total()).isEqualByComparingTo("100.00");
    }

    @Test
    void total_leavesOutExpiredItems_andTheFeeOnceNothingIsLeftToPay() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        order.addItem(UUID.randomUUID(), null, "A", new BigDecimal("100.00"), "MXN", 1, 10, OrderItemType.PRODUCT);

        order.expireReservedItems(OffsetDateTime.now().plusMinutes(11));

        assertThat(order.total()).isEqualByComparingTo("0.00");
        assertThat(order.getBuyerServiceFee()).isEqualByComparingTo("2.00");
    }

    @Test
    void total_ofAPaidStoreOrder_countsPaidItemsAndTheFee() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        var paid = order.addItem(UUID.randomUUID(), null, "A", new BigDecimal("150.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        var unpaid = order.addItem(UUID.randomUUID(), null, "B (expires)", new BigDecimal("999.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.confirmItemPayment(paid.getId());
        order.expireReservedItems(unpaid.getReservedUntil().plusSeconds(1));
        order.finalizeWith("Calle 1");

        assertThat(order.total()).isEqualByComparingTo("152.00");
    }

    @Test
    void serviceFee_isNeitherGmvNorCommissionBase() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        var item = order.addItem(UUID.randomUUID(), null, "A", new BigDecimal("200.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.confirmItemPayment(item.getId());
        order.finalizeWith("Calle 1");

        order.freezeCommission(new BigDecimal("0.075"));

        assertThat(order.paidSubtotal()).isEqualByComparingTo("200.00");
        assertThat(order.getCommissionAmount()).isEqualByComparingTo("15.00");
        assertThat(order.total()).isEqualByComparingTo("202.00");
    }

    @Test
    void serviceFee_isFrozenThroughTheOrderLifecycle() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        var item = order.addItem(UUID.randomUUID(), null, "A", new BigDecimal("200.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.confirmItemPayment(item.getId());
        order.finalizeWith("Calle 1");
        order.markShipped("TRACK-1");
        order.markDelivered();

        assertThat(order.getBuyerServiceFee()).isEqualByComparingTo("2.00");
    }

    // --- amount breakdown: products + shipping + service fee = total ---

    private static void assertBreakdownAddsUpToTotal(Order order) {
        assertThat(order.productsSubtotal().add(order.shippingTotal()).add(order.effectiveServiceFee()))
                .isEqualByComparingTo(order.total());
    }

    @Test
    void breakdown_ofAStoreOrder_splitsProductsShippingAndServiceFee() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        order.addItem(UUID.randomUUID(), null, "A", new BigDecimal("100.00"), "MXN", 2, 10, OrderItemType.PRODUCT);
        order.addItem(UUID.randomUUID(), null, "Hot", new BigDecimal("50.00"), "MXN", 1, 10, OrderItemType.HOT_PRODUCT);
        order.addItem(null, null, "Envío", new BigDecimal("99.00"), "MXN", 1, 10, OrderItemType.SHIPPING);

        assertThat(order.productsSubtotal()).isEqualTo(new BigDecimal("250.00"));
        assertThat(order.shippingTotal()).isEqualTo(new BigDecimal("99.00"));
        assertThat(order.effectiveServiceFee()).isEqualTo(new BigDecimal("2.00"));
        assertThat(order.total()).isEqualByComparingTo("351.00");
        assertBreakdownAddsUpToTotal(order);
    }

    @Test
    void breakdown_ofALiveOrder_hasNoServiceFee() {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");
        order.addItem(UUID.randomUUID(), null, "A", new BigDecimal("100.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.addItem(null, null, "Envío", new BigDecimal("80.00"), "MXN", 1, 10, OrderItemType.SHIPPING);

        assertThat(order.productsSubtotal()).isEqualTo(new BigDecimal("100.00"));
        assertThat(order.shippingTotal()).isEqualTo(new BigDecimal("80.00"));
        assertThat(order.effectiveServiceFee()).isEqualTo(new BigDecimal("0.00"));
        assertThat(order.total()).isEqualByComparingTo("180.00");
        assertBreakdownAddsUpToTotal(order);
    }

    @Test
    void breakdown_leavesOutExpiredItems() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        var kept = order.addItem(UUID.randomUUID(), null, "Kept", new BigDecimal("150.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        var gone = order.addItem(UUID.randomUUID(), null, "Gone", new BigDecimal("999.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        var goneShipping = order.addItem(null, null, "Envío", new BigDecimal("99.00"), "MXN", 1, 10, OrderItemType.SHIPPING);
        order.confirmItemPayment(kept.getId());
        order.expireReservedItems(gone.getReservedUntil().plusSeconds(1));

        assertThat(goneShipping.getStatus()).isEqualTo(OrderItemStatus.EXPIRED);
        assertThat(order.productsSubtotal()).isEqualTo(new BigDecimal("150.00"));
        assertThat(order.shippingTotal()).isEqualTo(new BigDecimal("0.00"));
        assertThat(order.effectiveServiceFee()).isEqualTo(new BigDecimal("2.00"));
        assertThat(order.total()).isEqualByComparingTo("152.00");
        assertBreakdownAddsUpToTotal(order);
    }

    @Test
    void breakdown_ofAnAllExpiredOrder_isAllZero_soTheFeeIsNeverShownAlone() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        order.addItem(UUID.randomUUID(), null, "A", new BigDecimal("100.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.addItem(null, null, "Envío", new BigDecimal("99.00"), "MXN", 1, 10, OrderItemType.SHIPPING);

        order.expireReservedItems(OffsetDateTime.now().plusMinutes(11));

        assertThat(order.productsSubtotal()).isEqualTo(new BigDecimal("0.00"));
        assertThat(order.shippingTotal()).isEqualTo(new BigDecimal("0.00"));
        assertThat(order.effectiveServiceFee()).isEqualTo(new BigDecimal("0.00"));
        assertThat(order.total()).isEqualByComparingTo("0.00");
        assertBreakdownAddsUpToTotal(order);
    }

    @Test
    void breakdown_ofAnEmptyOrder_isAllZero() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());

        assertThat(order.productsSubtotal()).isEqualTo(new BigDecimal("0.00"));
        assertThat(order.shippingTotal()).isEqualTo(new BigDecimal("0.00"));
        assertThat(order.effectiveServiceFee()).isEqualTo(new BigDecimal("0.00"));
        assertThat(order.total()).isEqualByComparingTo("0.00");
    }

    @Test
    void cancelledOrder_chargesNoServiceFee_butKeepsTheStoredFee() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        order.addItem(UUID.randomUUID(), null, "Never paid", new BigDecimal("100.00"), "MXN", 1, 10, OrderItemType.PRODUCT);

        order.finalizeWith("Calle 1");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.effectiveServiceFee()).isEqualTo(new BigDecimal("0.00"));
        assertThat(order.getBuyerServiceFee()).isEqualByComparingTo("2.00");
        assertThat(order.total()).isEqualByComparingTo("100.00");
        assertBreakdownAddsUpToTotal(order);
    }

    @Test
    void paidStoreOrder_keepsItsServiceFeeThroughShippingAndDelivery() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        var item = order.addItem(UUID.randomUUID(), null, "A", new BigDecimal("200.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.confirmItemPayment(item.getId());
        order.finalizeWith("Calle 1");
        order.markShipped("TRACK-1");
        order.markDelivered();

        assertThat(order.effectiveServiceFee()).isEqualTo(new BigDecimal("2.00"));
        assertThat(order.total()).isEqualByComparingTo("202.00");
        assertBreakdownAddsUpToTotal(order);
    }

    private static Order paidLiveOrder(String unitPrice) {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");
        var item = order.addItem(UUID.randomUUID(), null, "Playera", new BigDecimal(unitPrice), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.confirmItemPayment(item.getId());
        order.finalizeWith("Calle 1");
        return order;
    }
}
