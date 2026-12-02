package com.livecomerce.review.application;

import com.livecomerce.live.LoadLiveTitlesPort;
import com.livecomerce.order.LoadOrderSaleOriginsPort;
import com.livecomerce.review.application.query.SalesChannel;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * The review lists against the real review persistence adapters and a real transaction manager
 * (Flyway-migrated PostgreSQL). The test methods run outside any test transaction, so each service
 * call is exactly what production does:
 * <ul>
 *   <li>the page (photos and product ratings, which are lazy) is loaded and mapped in its own
 *       read-only transaction, which is closed before the origins are resolved;</li>
 *   <li>the origin lookups run with no active transaction and no connection held by the page
 *       (at most one connection per request at any time);</li>
 *   <li>a failing lookup that is itself transactional, as every repository call is, still returns
 *       the page with null origins.</li>
 * </ul>
 * Rows are committed, so they are deleted after each test.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ListSellerReviewsService.class, ListProductReviewsService.class, PurchaseOriginResolver.class,
        ReviewOriginDegradationTransactionTest.Config.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ReviewOriginDegradationTransactionTest {

    @TestConfiguration
    @ComponentScan("com.livecomerce.review.infrastructure.persistence")
    static class Config {
        @Bean MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }

        @Bean TransactionalFailure transactionalFailure() {
            return new TransactionalFailure();
        }

        @Bean ScriptedSaleOriginsPort scriptedSaleOriginsPort(TransactionalFailure failure, DataSource dataSource)
                throws SQLException {
            return new ScriptedSaleOriginsPort(failure, dataSource.unwrap(HikariDataSource.class));
        }
    }

    /** Fails inside its own transaction, like a repository whose database is down. */
    static class TransactionalFailure {
        @Transactional(readOnly = true)
        public Map<UUID, LoadOrderSaleOriginsPort.SaleOrigin> fail() {
            throw new DataAccessResourceFailureException("orders unavailable");
        }
    }

    /**
     * Records, when called, whether a transaction is active and how many pool connections are in
     * use (a suspended outer transaction would still hold one); then fails or answers as scripted.
     */
    static class ScriptedSaleOriginsPort implements LoadOrderSaleOriginsPort {
        private final TransactionalFailure failure;
        private final HikariDataSource pool;
        volatile Boolean transactionActiveAtCall;
        volatile Integer connectionsInUseAtCall;
        volatile boolean fail;
        volatile Map<UUID, SaleOrigin> answer = Map.of();

        ScriptedSaleOriginsPort(TransactionalFailure failure, HikariDataSource pool) {
            this.failure = failure;
            this.pool = pool;
        }

        @Override
        public Map<UUID, SaleOrigin> loadSaleOrigins(Collection<UUID> orderIds) {
            transactionActiveAtCall = TransactionSynchronizationManager.isActualTransactionActive();
            connectionsInUseAtCall = pool.getHikariPoolMXBean().getActiveConnections();
            return fail ? failure.fail() : answer;
        }
    }

    @Autowired ListSellerReviewsService sellerReviews;
    @Autowired ListProductReviewsService productReviews;
    @Autowired ScriptedSaleOriginsPort saleOriginsPort;
    @Autowired JdbcTemplate jdbc;

    @MockitoBean LoadLiveTitlesPort liveTitlesPort;

    private UUID sellerId;
    private UUID buyerId;
    private UUID storeId;
    private UUID productId;
    private UUID liveId;
    private UUID orderId;
    private UUID orderItemId;

    @BeforeEach
    void seedACommittedReviewWithPhotoAndProductRating() {
        sellerId    = seedUser("SELLER");
        buyerId     = seedUser("BUYER");
        storeId     = UUID.randomUUID();
        productId   = UUID.randomUUID();
        liveId      = UUID.randomUUID();
        orderId     = UUID.randomUUID();
        orderItemId = UUID.randomUUID();
        jdbc.update("INSERT INTO stores (id, user_id, name, slug) VALUES (?, ?, 'Test Store', ?)",
                storeId, sellerId, "store-" + storeId);
        jdbc.update("INSERT INTO products (id, store_id, name, base_price) VALUES (?, ?, 'Test Product', 10.00)",
                productId, storeId);
        jdbc.update("INSERT INTO lives (id, seller_id, title, status) VALUES (?, ?, 'Spring drop', 'ENDED')",
                liveId, sellerId);
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, live_id, store_id, seller_id, sales_channel, status)
                VALUES (?, ?, ?, ?, ?, 'LIVE', 'DELIVERED')
                """, orderId, buyerId, liveId, storeId, sellerId);
        jdbc.update("""
                INSERT INTO order_items (id, order_id, product_name, unit_price, quantity, subtotal, status, item_type)
                VALUES (?, ?, 'Test Product', 10.00, 1, 10.00, 'PAID', 'HOT_PRODUCT')
                """, orderItemId, orderId);
        jdbc.update("""
                INSERT INTO reviews (order_id, seller_id, store_id, buyer_id, description_accuracy_rating,
                                     packaging_condition_rating, delivery_timeliness_rating,
                                     seller_attention_rating, ranking_impact_score, anonymous)
                VALUES (?, ?, ?, ?, 4, 3, 3, 3, 3.30, true)
                """, orderId, sellerId, storeId, buyerId);
        jdbc.update("INSERT INTO review_photos (id, review_order_id, url, position) VALUES (?, ?, 'https://cdn/p.jpg', 0)",
                UUID.randomUUID(), orderId);
        jdbc.update("""
                INSERT INTO product_ratings (id, review_order_id, order_item_id, product_id, rating)
                VALUES (?, ?, ?, ?, 4)
                """, UUID.randomUUID(), orderId, orderItemId, productId);
        saleOriginsPort.fail = false;
        saleOriginsPort.answer = Map.of();
        saleOriginsPort.transactionActiveAtCall = null;
        saleOriginsPort.connectionsInUseAtCall = null;
    }

    @AfterEach
    void deleteTheCommittedRows() {
        jdbc.update("DELETE FROM product_ratings WHERE review_order_id = ?", orderId);
        jdbc.update("DELETE FROM review_photos WHERE review_order_id = ?", orderId);
        jdbc.update("DELETE FROM reviews WHERE order_id = ?", orderId);
        jdbc.update("DELETE FROM order_items WHERE order_id = ?", orderId);
        jdbc.update("DELETE FROM orders WHERE id = ?", orderId);
        jdbc.update("DELETE FROM lives WHERE id = ?", liveId);
        jdbc.update("DELETE FROM products WHERE id = ?", productId);
        jdbc.update("DELETE FROM stores WHERE id = ?", storeId);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", sellerId, buyerId);
    }

    @Test
    void listBySeller_failingTransactionalLookup_stillReturnsTheFullyMappedPage_withNoTransactionAroundTheLookup() {
        saleOriginsPort.fail = true;

        var page = sellerReviews.listBySeller(sellerId, PageRequest.of(0, 20));

        assertThat(page.getContent()).hasSize(1);
        var view = page.getContent().getFirst();
        assertThat(view.photoUrls()).containsExactly("https://cdn/p.jpg");
        assertThat(view.productRatings()).hasSize(1);
        assertThat(view.salesChannel()).isNull();
        assertThat(view.purchasedInLiveTitle()).isNull();
        assertThat(saleOriginsPort.transactionActiveAtCall).isFalse();
        assertThat(saleOriginsPort.connectionsInUseAtCall).isZero();
    }

    @Test
    void listByProduct_failingTransactionalLookup_stillReturnsTheFullyMappedPage_withNoTransactionAroundTheLookup() {
        saleOriginsPort.fail = true;

        var page = productReviews.listByProduct(productId, PageRequest.of(0, 20));

        assertThat(page.getContent()).hasSize(1);
        var view = page.getContent().getFirst();
        assertThat(view.photoUrls()).containsExactly("https://cdn/p.jpg");
        assertThat(view.productRatings()).hasSize(1);
        assertThat(view.salesChannel()).isNull();
        assertThat(saleOriginsPort.transactionActiveAtCall).isFalse();
        assertThat(saleOriginsPort.connectionsInUseAtCall).isZero();
    }

    @Test
    void listByStore_resolvesOriginsAfterThePageTransactionClosed() {
        saleOriginsPort.answer = Map.of(orderId,
                new LoadOrderSaleOriginsPort.SaleOrigin(LoadOrderSaleOriginsPort.SaleOrigin.Channel.LIVE, liveId));
        Boolean[] transactionActiveAtTitles = new Boolean[1];
        when(liveTitlesPort.loadTitles(any())).thenAnswer(invocation -> {
            transactionActiveAtTitles[0] = TransactionSynchronizationManager.isActualTransactionActive();
            return Map.of(liveId, "Spring drop");
        });

        var view = sellerReviews.listByStore(storeId, PageRequest.of(0, 20)).getContent().getFirst();

        assertThat(view.salesChannel()).isEqualTo(SalesChannel.LIVE);
        assertThat(view.purchasedInLiveTitle()).isEqualTo("Spring drop");
        assertThat(view.photoUrls()).containsExactly("https://cdn/p.jpg");
        assertThat(saleOriginsPort.transactionActiveAtCall).isFalse();
        assertThat(saleOriginsPort.connectionsInUseAtCall).isZero();
        assertThat(transactionActiveAtTitles[0]).isFalse();
    }

    private UUID seedUser(String role) {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', ?, 'Test', 'User')
                """, id, role.toLowerCase() + "-" + id + "@test.com", role);
        return id;
    }
}
