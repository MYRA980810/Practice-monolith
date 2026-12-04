package com.livecomerce.analytics.infrastructure.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Seller sales analytics against real PostgreSQL (Flyway-migrated, rolled back per test). They are
 * scoped by {@code orders.seller_id}, so a seller without a store (live-only) gets its numbers,
 * and the commission is the one frozen on each order when it became PAID.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(AnalyticsPersistenceAdapter.class)
class AnalyticsPersistenceAdapterTest {

    @Autowired AnalyticsPersistenceAdapter adapter;
    @Autowired JdbcTemplate jdbc;

    private final OffsetDateTime from = OffsetDateTime.now().minusDays(1);
    private final OffsetDateTime to   = OffsetDateTime.now().plusDays(1);

    // --- commission ---

    @Test
    void loadCommission_sumsTheFrozenCommissionOfTheSellersOrdersPaidInTheRange() {
        var seller = seedUser("SELLER");
        var other  = seedUser("SELLER");
        var live   = seedLive(seller);

        seedPaidOrder(seller, live, OffsetDateTime.now(), new BigDecimal("8.00"));
        seedPaidOrder(seller, live, OffsetDateTime.now(), new BigDecimal("1.50"));
        // paid outside the range
        seedPaidOrder(seller, live, OffsetDateTime.now().minusDays(10), new BigDecimal("50.00"));
        // another seller's order
        seedPaidOrder(other, seedLive(other), OffsetDateTime.now(), new BigDecimal("100.00"));

        assertThat(adapter.loadCommission(seller, from, to)).isEqualByComparingTo("9.50");
    }

    @Test
    void loadCommission_ordersPaidBeforeTheCommissionEngine_countAsZero() {
        var seller = seedUser("SELLER");
        var live   = seedLive(seller);

        // paid before V64: paid_at backfilled, commission_rate/amount left NULL
        seedPaidOrder(seller, live, OffsetDateTime.now(), null);
        seedPaidOrder(seller, live, OffsetDateTime.now(), new BigDecimal("2.25"));

        assertThat(adapter.loadCommission(seller, from, to)).isEqualByComparingTo("2.25");
    }

    @Test
    void loadCommission_noOrders_isZero() {
        assertThat(adapter.loadCommission(seedUser("SELLER"), from, to)).isEqualByComparingTo("0");
    }

    // --- summary / channel comparison for a seller without a store ---

    @Test
    void loadSummary_storelessSeller_countsItsLiveOrders() {
        var seller = seedUser("SELLER");
        var order  = seedPaidOrder(seller, seedLive(seller), OffsetDateTime.now(), new BigDecimal("4.00"));
        seedPaidItem(order, new BigDecimal("50.00"));

        var summary = adapter.loadSummary(seller, from, to);

        assertThat(summary.totalRevenue()).isEqualByComparingTo("50.00");
        assertThat(summary.totalOrders()).isEqualTo(1L);
        assertThat(summary.paidOrders()).isEqualTo(1L);
        assertThat(summary.averageOrderValue()).isEqualByComparingTo("50.00");
    }

    @Test
    void loadChannelComparison_storelessSeller_countsItsLiveOrders() {
        var seller = seedUser("SELLER");
        var order  = seedPaidOrder(seller, seedLive(seller), OffsetDateTime.now(), new BigDecimal("2.40"));
        seedPaidItem(order, new BigDecimal("30.00"));

        var comparison = adapter.loadChannelComparison(seller, from, to);

        assertThat(comparison.storeOrders()).isZero();
        assertThat(comparison.liveRevenue()).isEqualByComparingTo("30.00");
        assertThat(comparison.liveOrders()).isEqualTo(1L);
    }

    @Test
    void loadSummary_cancelledOrder_countsTowardsTheCancellationRate() {
        var seller = seedUser("SELLER");
        var live   = seedLive(seller);
        var paid   = seedPaidOrder(seller, live, OffsetDateTime.now(), new BigDecimal("4.00"));
        seedPaidItem(paid, new BigDecimal("50.00"));
        // a cancelled order never gets PAID items: its reservation expired
        var cancelled = seedOrder(seller, live, null, "LIVE", "CANCELLED");
        seedItem(cancelled, new BigDecimal("20.00"), "EXPIRED", "HOT_PRODUCT");

        var summary = adapter.loadSummary(seller, from, to);

        assertThat(summary.cancelledOrders()).isEqualTo(1L);
        assertThat(summary.totalOrders()).isEqualTo(2L);
        assertThat(summary.cancellationRate()).isEqualTo(0.5);
    }

    // --- seeding helpers ---

    private UUID seedUser(String role) {
        var userId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', ?, 'Test', 'User')
                """, userId, role.toLowerCase() + "-" + userId + "@test.com", role);
        return userId;
    }

    private UUID seedLive(UUID sellerId) {
        var liveId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lives (id, seller_id, title, status, peak_viewers, ended_at)
                VALUES (?, ?, 'Live', 'ENDED', 0, now())
                """, liveId, sellerId);
        return liveId;
    }

    /** A LIVE-channel PAID order with no store, as a store-less seller's orders are. */
    private UUID seedPaidOrder(UUID sellerId, UUID liveId, OffsetDateTime paidAt, BigDecimal commission) {
        var orderId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, live_id, store_id, seller_id, sales_channel, status,
                    paid_at, commission_rate, commission_amount)
                VALUES (?, ?, ?, NULL, ?, 'LIVE', 'PAID', ?, ?, ?)
                """, orderId, seedUser("BUYER"), liveId, sellerId, paidAt,
                commission == null ? null : new BigDecimal("0.0800"), commission);
        return orderId;
    }

    private UUID seedOrder(UUID sellerId, UUID liveId, UUID storeId, String channel, String status) {
        var orderId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, live_id, store_id, seller_id, sales_channel, status)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, orderId, seedUser("BUYER"), liveId, storeId, sellerId, channel, status);
        return orderId;
    }

    private void seedItem(UUID orderId, BigDecimal subtotal, String status, String itemType) {
        jdbc.update("""
                INSERT INTO order_items (id, order_id, product_name, unit_price, quantity, subtotal, status,
                    paid_at, item_type)
                VALUES (?, ?, 'Item', ?, 1, ?, ?, CASE WHEN ? = 'PAID' THEN now() END, ?)
                """, UUID.randomUUID(), orderId, subtotal, subtotal, status, status, itemType);
    }

    private void seedPaidItem(UUID orderId, BigDecimal subtotal) {
        jdbc.update("""
                INSERT INTO order_items (id, order_id, product_name, unit_price, quantity, subtotal, status,
                    paid_at, item_type)
                VALUES (?, ?, 'Live product', ?, 1, ?, 'PAID', now(), 'HOT_PRODUCT')
                """, UUID.randomUUID(), orderId, subtotal, subtotal);
    }
}
