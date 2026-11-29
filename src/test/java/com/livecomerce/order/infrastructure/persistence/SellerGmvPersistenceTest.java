package com.livecomerce.order.infrastructure.persistence;

import com.livecomerce.order.domain.SalesChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The 90-day GMV query and the commission columns, against the real Flyway-migrated PostgreSQL
 * schema. Rows are seeded through JDBC (see {@link OrderSellerPersistenceTest} for why) and rolled
 * back after each test.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({SellerGmvPersistenceAdapter.class, OrderPersistenceAdapter.class})
class SellerGmvPersistenceTest {

    @Autowired SellerGmvPersistenceAdapter gmvAdapter;
    @Autowired OrderPersistenceAdapter orderAdapter;
    @Autowired JdbcTemplate jdbc;

    private OffsetDateTime now;
    private OffsetDateTime since;
    private UUID sellerId;
    private UUID storeId;

    @BeforeEach
    void setUp() {
        now      = OffsetDateTime.now();
        since    = now.minusDays(90);
        sellerId = seedUser("SELLER");
        storeId  = seedStore(sellerId);
    }

    @Test
    void sumsPaidItemSubtotals_ofPaidShippedAndDeliveredOrders_withinTheWindow() {
        seedLiveOrder(sellerId, "PAID",      now.minusDays(1),  "100.00");
        seedLiveOrder(sellerId, "SHIPPED",   now.minusDays(30), "200.00");
        seedLiveOrder(sellerId, "DELIVERED", now.minusDays(89), "300.00");

        assertThat(gmvAdapter.sumPaidGmv(sellerId, SalesChannel.LIVE, since, null))
                .isEqualByComparingTo("600.00");
    }

    @Test
    void excludesOpenAndCancelledOrders() {
        seedLiveOrder(sellerId, "PAID",      now.minusDays(1), "100.00");
        seedLiveOrder(sellerId, "OPEN",      null,             "500.00");
        seedLiveOrder(sellerId, "CANCELLED", null,             "700.00");

        assertThat(gmvAdapter.sumPaidGmv(sellerId, SalesChannel.LIVE, since, null))
                .isEqualByComparingTo("100.00");
    }

    @Test
    void excludesOrdersPaidBeforeTheWindow() {
        seedLiveOrder(sellerId, "PAID",      now.minusDays(1),  "100.00");
        seedLiveOrder(sellerId, "DELIVERED", now.minusDays(91), "900.00");

        assertThat(gmvAdapter.sumPaidGmv(sellerId, SalesChannel.LIVE, since, null))
                .isEqualByComparingTo("100.00");
    }

    @Test
    void excludesOtherSellersAndTheOtherChannel() {
        seedLiveOrder(sellerId, "PAID", now.minusDays(1), "100.00");
        seedStoreOrder(sellerId, storeId, "PAID", now.minusDays(1), "40.00");
        var other = seedUser("SELLER");
        seedLiveOrder(other, "PAID", now.minusDays(1), "800.00");
        seedStoreOrder(other, seedStore(other), "PAID", now.minusDays(1), "800.00");

        assertThat(gmvAdapter.sumPaidGmv(sellerId, SalesChannel.LIVE, since, null))
                .isEqualByComparingTo("100.00");
        assertThat(gmvAdapter.sumPaidGmv(sellerId, SalesChannel.STORE, since, null))
                .isEqualByComparingTo("40.00");
    }

    @Test
    void countsOnlyPaidItems_neverExpiredOrReservedOnes() {
        var orderId = seedLiveOrder(sellerId, "PAID", now.minusDays(1), "100.00");
        seedItem(orderId, "EXPIRED", "250.00");
        seedItem(orderId, "RESERVED", "75.00");

        assertThat(gmvAdapter.sumPaidGmv(sellerId, SalesChannel.LIVE, since, null))
                .isEqualByComparingTo("100.00");
    }

    @Test
    void neverCountsShippingItems() {
        var orderId = seedLiveOrder(sellerId, "PAID", now.minusDays(1), "100.00");
        jdbc.update("""
                INSERT INTO order_items (id, order_id, item_type, product_name, unit_price, quantity, subtotal, status)
                VALUES (?, ?, 'SHIPPING', 'Envío', 99.00, 1, 99.00, 'PAID')
                """, UUID.randomUUID(), orderId);

        assertThat(gmvAdapter.sumPaidGmv(sellerId, SalesChannel.LIVE, since, null))
                .isEqualByComparingTo("100.00");
    }

    @Test
    void canExcludeTheOrderBeingPaid() {
        seedLiveOrder(sellerId, "PAID", now.minusDays(1), "100.00");
        var beingPaid = seedLiveOrder(sellerId, "PAID", now, "5000.00");

        assertThat(gmvAdapter.sumPaidGmv(sellerId, SalesChannel.LIVE, since, beingPaid))
                .isEqualByComparingTo("100.00");
        assertThat(gmvAdapter.sumPaidGmv(sellerId, SalesChannel.LIVE, since, null))
                .isEqualByComparingTo("5100.00");
    }

    @Test
    void noSales_isZero() {
        assertThat(gmvAdapter.sumPaidGmv(sellerId, SalesChannel.LIVE, since, null))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    // --- commission columns ---

    @Test
    void frozenCommission_isMappedOnTheOrder() {
        var orderId = seedLiveOrder(sellerId, "PAID", now.minusDays(1), "100.00");
        jdbc.update("UPDATE orders SET commission_rate = 0.015, commission_amount = 1.50 WHERE id = ?", orderId);

        var order = orderAdapter.loadById(orderId).orElseThrow();
        assertThat(order.getCommissionRate()).isEqualByComparingTo("0.015");
        assertThat(order.getCommissionAmount()).isEqualByComparingTo("1.50");
        assertThat(order.getPaidAt()).isNotNull();
    }

    @Test
    void schema_rejectsARateOutsideZeroToOne() {
        var orderId = seedLiveOrder(sellerId, "PAID", now.minusDays(1), "100.00");

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE orders SET commission_rate = 0, commission_amount = 0 WHERE id = ?", orderId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void schema_rejectsARateWithoutAmount() {
        var orderId = seedLiveOrder(sellerId, "PAID", now.minusDays(1), "100.00");

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE orders SET commission_rate = 0.08 WHERE id = ?", orderId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // --- seeding ---

    private UUID seedLiveOrder(UUID seller, String status, OffsetDateTime paidAt, String paidSubtotal) {
        var orderId = UUID.randomUUID();
        // A fresh buyer per order: orders are unique per (buyer, live).
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, live_id, seller_id, sales_channel, status, paid_at)
                VALUES (?, ?, ?, ?, 'LIVE', ?, ?)
                """, orderId, seedUser("BUYER"), seedLive(seller), seller, status, paidAt);
        seedItem(orderId, "PAID", paidSubtotal);
        return orderId;
    }

    private UUID seedStoreOrder(UUID seller, UUID store, String status, OffsetDateTime paidAt, String paidSubtotal) {
        var orderId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, store_id, seller_id, sales_channel, status, paid_at)
                VALUES (?, ?, ?, ?, 'STORE', ?, ?)
                """, orderId, seedUser("BUYER"), store, seller, status, paidAt);
        seedItem(orderId, "PAID", paidSubtotal);
        return orderId;
    }

    private void seedItem(UUID orderId, String status, String subtotal) {
        jdbc.update("""
                INSERT INTO order_items (id, order_id, item_type, product_name, unit_price, quantity, subtotal, status)
                VALUES (?, ?, 'HOT_PRODUCT', 'Producto', ?, 1, ?, ?)
                """, UUID.randomUUID(), orderId, new BigDecimal(subtotal), new BigDecimal(subtotal), status);
    }

    private UUID seedUser(String role) {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', ?, 'Test', 'User')
                """, id, role.toLowerCase() + "-" + id + "@test.com", role);
        return id;
    }

    private UUID seedStore(UUID ownerId) {
        var id = UUID.randomUUID();
        jdbc.update("INSERT INTO stores (id, user_id, name, slug) VALUES (?, ?, 'Test Store', ?)",
                id, ownerId, "store-" + id);
        return id;
    }

    private UUID seedLive(UUID seller) {
        var id = UUID.randomUUID();
        jdbc.update("INSERT INTO lives (id, seller_id, title, status) VALUES (?, ?, 'Test live', 'ENDED')",
                id, seller);
        return id;
    }
}
