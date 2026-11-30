package com.livecomerce.order.infrastructure.persistence;

import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderListFilter;
import com.livecomerce.order.domain.OrderStatus;
import com.livecomerce.order.domain.SalesChannel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Seller/buyer order lists against the real (Flyway-migrated) PostgreSQL schema. Each test is
 * rolled back ({@code @DataJpaTest} default). Rows are seeded through JDBC, like
 * {@link OrderSellerPersistenceTest}.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OrderPersistenceAdapter.class, LiveProductImagePersistenceAdapter.class})
class OrderListPersistenceTest {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    private static final OrderListFilter NO_FILTER = OrderListFilter.none();
    private static final OffsetDateTime T0 = OffsetDateTime.of(2026, 11, 10, 12, 0, 0, 0, ZoneOffset.UTC);

    @Autowired OrderPersistenceAdapter adapter;
    @Autowired LiveProductImagePersistenceAdapter imageAdapter;
    @Autowired JdbcTemplate jdbc;

    @Test
    void sellerOrders_areOnlyTheSellersOwn_newestFirst_withTheirItems() {
        var seller = seedUser("SELLER");
        var other  = seedUser("SELLER");
        var buyer  = seedUser("BUYER");
        var store  = seedStore(seller);

        var older = seedStoreOrder(buyer, seller, store, "PAID", T0.minusDays(2));
        var newer = seedStoreOrder(buyer, seller, store, "OPEN", T0);
        var live  = seedLiveOrder(buyer, seller, seedLive(seller), "SHIPPED", T0.minusDays(1));
        seedStoreOrder(buyer, other, seedStore(other), "PAID", T0.plusDays(1));
        seedItem(newer);
        seedItem(newer);

        var page = adapter.searchBySeller(seller, NO_FILTER, PageRequest.of(0, 20, NEWEST_FIRST));

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).extracting(Order::getId).containsExactly(newer, live, older);
        assertThat(page.getContent().getFirst().getItems()).hasSize(2);
        assertThat(adapter.searchBySeller(UUID.randomUUID(), NO_FILTER, PageRequest.of(0, 20, NEWEST_FIRST)))
                .isEmpty();
    }

    @Test
    void buyerOrders_areOnlyTheBuyersOwn() {
        var seller = seedUser("SELLER");
        var store  = seedStore(seller);
        var buyer  = seedUser("BUYER");
        var stranger = seedUser("BUYER");

        var own = seedStoreOrder(buyer, seller, store, "PAID", T0);
        seedStoreOrder(stranger, seller, store, "PAID", T0.plusHours(1));

        var page = adapter.searchByBuyer(buyer, NO_FILTER, PageRequest.of(0, 20, NEWEST_FIRST));

        assertThat(page.getContent()).extracting(Order::getId).containsExactly(own);
    }

    @Test
    void filters_channelStatusesAndHalfOpenDateRange() {
        var seller = seedUser("SELLER");
        var buyer  = seedUser("BUYER");
        var store  = seedStore(seller);

        var storePaidInRange    = seedStoreOrder(buyer, seller, store, "PAID", T0);
        var storeShippedAtFrom  = seedStoreOrder(buyer, seller, store, "SHIPPED", T0.minusDays(1));
        seedStoreOrder(buyer, seller, store, "OPEN", T0);                       // status filtered out
        seedStoreOrder(buyer, seller, store, "PAID", T0.plusDays(1));           // == to: excluded
        seedStoreOrder(buyer, seller, store, "PAID", T0.minusDays(1).minusSeconds(1)); // before from
        seedLiveOrder(buyer, seller, seedLive(seller), "PAID", T0);             // channel filtered out

        var filter = new OrderListFilter(SalesChannel.STORE, Set.of(OrderStatus.PAID, OrderStatus.SHIPPED),
                T0.minusDays(1), T0.plusDays(1));
        var page = adapter.searchBySeller(seller, filter, PageRequest.of(0, 20, NEWEST_FIRST));

        assertThat(page.getContent()).extracting(Order::getId).containsExactly(storePaidInRange, storeShippedAtFrom);
        assertThat(page.getTotalElements()).isEqualTo(2);
    }

    @Test
    void paging_countsEveryMatch_andBreaksCreatedAtTiesById() {
        var seller = seedUser("SELLER");
        var buyer  = seedUser("BUYER");
        var store  = seedStore(seller);
        var low  = UUID.fromString("00000000-0000-0000-0000-000000000001");
        var high = UUID.fromString("00000000-0000-0000-0000-000000000002");
        seedStoreOrder(low, buyer, seller, store, "PAID", T0);
        seedStoreOrder(high, buyer, seller, store, "PAID", T0);
        var oldest = seedStoreOrder(buyer, seller, store, "PAID", T0.minusDays(1));
        seedItem(low);
        seedItem(high);

        var first  = adapter.searchBySeller(seller, NO_FILTER, PageRequest.of(0, 2, NEWEST_FIRST));
        var second = adapter.searchBySeller(seller, NO_FILTER, PageRequest.of(1, 2, NEWEST_FIRST));

        assertThat(first.getTotalElements()).isEqualTo(3);
        assertThat(first.getTotalPages()).isEqualTo(2);
        assertThat(first.getContent()).extracting(Order::getId).containsExactly(high, low);
        assertThat(first.getContent()).allSatisfy(o -> assertThat(o.getItems()).hasSize(1));
        assertThat(second.getContent()).extracting(Order::getId).containsExactly(oldest);
    }

    @Test
    void liveImages_areLoadedForSeveralLivesInOneCall_keyedByLiveThenProduct() {
        var seller = seedUser("SELLER");
        var store  = seedStore(seller);
        var liveA  = seedLive(seller);
        var liveB  = seedLive(seller);
        var productA = seedLiveProduct(liveA, store, "https://cdn.test/a.jpg");
        var productB = seedLiveProduct(liveB, store, "https://cdn.test/b.jpg");
        seedLiveProduct(liveB, store, "https://cdn.test/unrelated.jpg");

        var images = imageAdapter.findImageUrlsByLive(Set.of(liveA, liveB), Set.of(productA, productB));

        assertThat(images).containsOnlyKeys(liveA, liveB);
        assertThat(images.get(liveA)).isEqualTo(Map.of(productA, "https://cdn.test/a.jpg"));
        assertThat(images.get(liveB)).isEqualTo(Map.of(productB, "https://cdn.test/b.jpg"));
        assertThat(imageAdapter.findImageUrlsByLive(Set.of(), Set.of(productA))).isEmpty();
    }

    private UUID seedStoreOrder(UUID buyer, UUID seller, UUID store, String status, OffsetDateTime createdAt) {
        return seedStoreOrder(UUID.randomUUID(), buyer, seller, store, status, createdAt);
    }

    private UUID seedStoreOrder(UUID id, UUID buyer, UUID seller, UUID store, String status, OffsetDateTime createdAt) {
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, store_id, seller_id, sales_channel, status, created_at)
                VALUES (?, ?, ?, ?, 'STORE', ?, ?)
                """, id, buyer, store, seller, status, createdAt);
        return id;
    }

    private UUID seedLiveOrder(UUID buyer, UUID seller, UUID live, String status, OffsetDateTime createdAt) {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, live_id, seller_id, sales_channel, status, created_at)
                VALUES (?, ?, ?, ?, 'LIVE', ?, ?)
                """, id, buyer, live, seller, status, createdAt);
        return id;
    }

    private void seedItem(UUID orderId) {
        jdbc.update("""
                INSERT INTO order_items (id, order_id, item_type, product_name, unit_price, quantity, subtotal, status)
                VALUES (?, ?, 'SHIPPING', 'Envío', 99.00, 1, 99.00, 'PAID')
                """, UUID.randomUUID(), orderId);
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

    private UUID seedLiveProduct(UUID liveId, UUID storeId, String imageUrl) {
        var productId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO products (id, store_id, name, base_price)
                VALUES (?, ?, 'Test Product', 10.00)
                """, productId, storeId);
        var variantId = UUID.randomUUID();
        jdbc.update("INSERT INTO product_variants (id, product_id) VALUES (?, ?)", variantId, productId);
        jdbc.update("""
                INSERT INTO live_products (id, live_id, product_id, variant_id, product_name_snapshot,
                    price_snapshot, stock_allocated, image_url)
                VALUES (?, ?, ?, ?, 'Test Product', 10.00, 1, ?)
                """, UUID.randomUUID(), liveId, productId, variantId, imageUrl);
        return productId;
    }
}
