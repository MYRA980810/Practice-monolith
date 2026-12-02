package com.livecomerce.order.infrastructure.persistence;

import com.livecomerce.order.LoadOrderSaleOriginsPort.SaleOrigin;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Real PostgreSQL (Flyway-migrated, rolled back per test); rows seeded through JDBC. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(OrderSaleOriginsAdapter.class)
class OrderSaleOriginsAdapterTest {

    @Autowired OrderSaleOriginsAdapter adapter;
    @Autowired JdbcTemplate jdbc;

    @Test
    void loadSaleOrigins_returnsChannelAndLiveOfEachRequestedOrder_inOneBatch() {
        var sellerId = seedUser("SELLER");
        var buyerId  = seedUser("BUYER");
        var storeId  = seedStore(sellerId);
        var liveId   = seedLive(sellerId);
        var liveOrder  = seedOrder(buyerId, sellerId, liveId, null, "LIVE");
        var storeOrder = seedOrder(buyerId, sellerId, null, storeId, "STORE");
        seedOrder(seedUser("BUYER"), sellerId, liveId, null, "LIVE"); // not requested

        var origins = adapter.loadSaleOrigins(Set.of(liveOrder, storeOrder, UUID.randomUUID()));

        assertThat(origins).containsOnlyKeys(liveOrder, storeOrder);
        assertThat(origins.get(liveOrder)).isEqualTo(new SaleOrigin(SaleOrigin.Channel.LIVE, liveId));
        assertThat(origins.get(storeOrder)).isEqualTo(new SaleOrigin(SaleOrigin.Channel.STORE, null));
    }

    @Test
    void loadSaleOrigins_noIds_isEmpty() {
        assertThat(adapter.loadSaleOrigins(Set.of())).isEmpty();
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
        jdbc.update("INSERT INTO stores (id, user_id, name, slug) VALUES (?, ?, 'Test Store', ?)",
                storeId, ownerId, "store-" + storeId);
        return storeId;
    }

    private UUID seedLive(UUID sellerId) {
        var liveId = UUID.randomUUID();
        jdbc.update("INSERT INTO lives (id, seller_id, title, status) VALUES (?, ?, 'Test live', 'ENDED')",
                liveId, sellerId);
        return liveId;
    }

    private UUID seedOrder(UUID buyerId, UUID sellerId, UUID liveId, UUID storeId, String channel) {
        var orderId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, live_id, store_id, seller_id, sales_channel, status)
                VALUES (?, ?, ?, ?, ?, ?, 'DELIVERED')
                """, orderId, buyerId, liveId, storeId, sellerId, channel);
        return orderId;
    }
}
