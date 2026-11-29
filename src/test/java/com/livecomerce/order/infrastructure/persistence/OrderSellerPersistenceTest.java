package com.livecomerce.order.infrastructure.persistence;

import com.livecomerce.order.domain.SalesChannel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs against the real (Flyway-migrated) PostgreSQL schema: {@code orders.seller_id} and
 * {@code orders.sales_channel} are NOT NULL and the channel is CHECK-constrained, which only
 * a real database enforces. Each test is rolled back ({@code @DataJpaTest} default). Rows are
 * seeded through JDBC: writing an {@code Order} through JPA hits a pre-existing, unrelated
 * mapping issue ({@code shipping_address_snapshot} is jsonb but mapped as a plain String).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(OrderPersistenceAdapter.class)
class OrderSellerPersistenceTest {

    @Autowired OrderPersistenceAdapter adapter;
    @Autowired JdbcTemplate jdbc;

    @Test
    void liveOrder_persistsTheSellerAndLiveChannel() {
        var sellerId = seedUser("SELLER");
        var buyerId  = seedUser("BUYER");
        var liveId   = seedLive(sellerId);

        var orderId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, live_id, seller_id, sales_channel, status)
                VALUES (?, ?, ?, ?, 'LIVE', 'OPEN')
                """, orderId, buyerId, liveId, sellerId);

        var loaded = adapter.loadById(orderId).orElseThrow();
        assertThat(loaded.getSellerId()).isEqualTo(sellerId);
        assertThat(loaded.getSalesChannel()).isEqualTo(SalesChannel.LIVE);
        assertThat(loaded.getStoreId()).isNull();
    }

    @Test
    void storeOrder_persistsTheStoreOwnerAndStoreChannel() {
        var sellerId = seedUser("SELLER");
        var buyerId  = seedUser("BUYER");
        var storeId  = seedStore(sellerId);

        var orderId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, store_id, seller_id, sales_channel, status)
                VALUES (?, ?, ?, ?, 'STORE', 'OPEN')
                """, orderId, buyerId, storeId, sellerId);

        var loaded = adapter.loadById(orderId).orElseThrow();
        assertThat(loaded.getSellerId()).isEqualTo(sellerId);
        assertThat(loaded.getSalesChannel()).isEqualTo(SalesChannel.STORE);
        assertThat(loaded.getStoreId()).isEqualTo(storeId);
    }

    @Test
    void schema_rejectsAnOrderWithoutSeller() {
        var buyerId = seedUser("BUYER");
        var storeId = seedStore(seedUser("SELLER"));

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO orders (id, buyer_id, store_id, sales_channel, status)
                VALUES (?, ?, ?, 'STORE', 'OPEN')
                """, UUID.randomUUID(), buyerId, storeId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void schema_rejectsAnUnknownSalesChannel() {
        var sellerId = seedUser("SELLER");
        var buyerId  = seedUser("BUYER");
        var storeId  = seedStore(sellerId);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO orders (id, buyer_id, store_id, seller_id, sales_channel, status)
                VALUES (?, ?, ?, ?, 'MARKETPLACE', 'OPEN')
                """, UUID.randomUUID(), buyerId, storeId, sellerId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void schema_rejectsAStoreOrderWithoutStore() {
        var sellerId = seedUser("SELLER");
        var buyerId  = seedUser("BUYER");

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO orders (id, buyer_id, seller_id, sales_channel, status)
                VALUES (?, ?, ?, 'STORE', 'OPEN')
                """, UUID.randomUUID(), buyerId, sellerId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void storeOrder_persistsItsBuyerServiceFee() {
        var sellerId = seedUser("SELLER");
        var buyerId  = seedUser("BUYER");
        var storeId  = seedStore(sellerId);

        var orderId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, store_id, seller_id, sales_channel, status, buyer_service_fee)
                VALUES (?, ?, ?, ?, 'STORE', 'OPEN', 2.00)
                """, orderId, buyerId, storeId, sellerId);

        assertThat(adapter.loadById(orderId).orElseThrow().getBuyerServiceFee()).isEqualByComparingTo("2.00");
    }

    @Test
    void schema_defaultsTheBuyerServiceFeeToZero() {
        var sellerId = seedUser("SELLER");
        var buyerId  = seedUser("BUYER");
        var liveId   = seedLive(sellerId);

        var orderId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, live_id, seller_id, sales_channel, status)
                VALUES (?, ?, ?, ?, 'LIVE', 'OPEN')
                """, orderId, buyerId, liveId, sellerId);

        assertThat(adapter.loadById(orderId).orElseThrow().getBuyerServiceFee()).isEqualByComparingTo("0.00");
    }

    @Test
    void schema_rejectsANegativeBuyerServiceFee() {
        var sellerId = seedUser("SELLER");
        var buyerId  = seedUser("BUYER");
        var storeId  = seedStore(sellerId);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO orders (id, buyer_id, store_id, seller_id, sales_channel, status, buyer_service_fee)
                VALUES (?, ?, ?, ?, 'STORE', 'OPEN', -1.00)
                """, UUID.randomUUID(), buyerId, storeId, sellerId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void readyToShipByLive_isScopedByTheOrdersSeller_includingStoreLessSellers() {
        var storeLessSeller = seedUser("SELLER");
        var otherSeller     = seedUser("SELLER");
        var otherStore      = seedStore(otherSeller);
        var buyerId         = seedUser("BUYER");
        var liveId          = seedLive(storeLessSeller);

        var ownPaid = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, live_id, seller_id, sales_channel, status)
                VALUES (?, ?, ?, ?, 'LIVE', 'PAID')
                """, ownPaid, buyerId, liveId, storeLessSeller);
        // Same live, another seller's order (carrying that seller's store): never visible.
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, live_id, store_id, seller_id, sales_channel, status)
                VALUES (?, ?, ?, ?, ?, 'LIVE', 'PAID')
                """, UUID.randomUUID(), seedUser("BUYER"), liveId, otherStore, otherSeller);
        // Own order not yet paid: not ready to ship.
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, live_id, seller_id, sales_channel, status)
                VALUES (?, ?, ?, ?, 'LIVE', 'OPEN')
                """, UUID.randomUUID(), seedUser("BUYER"), liveId, storeLessSeller);

        assertThat(adapter.loadReadyToShipByLive(storeLessSeller, liveId))
                .extracting(o -> o.getId())
                .containsExactly(ownPaid);
        assertThat(adapter.loadReadyToShipByLive(otherSeller, liveId)).hasSize(1);
        assertThat(adapter.loadReadyToShipByLive(UUID.randomUUID(), liveId)).isEmpty();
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
        var storeId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO stores (id, user_id, name, slug)
                VALUES (?, ?, 'Test Store', ?)
                """, storeId, ownerId, "store-" + storeId);
        return storeId;
    }

    private UUID seedLive(UUID sellerId) {
        var liveId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lives (id, seller_id, title, status)
                VALUES (?, ?, 'Test live', 'LIVE')
                """, liveId, sellerId);
        return liveId;
    }
}
