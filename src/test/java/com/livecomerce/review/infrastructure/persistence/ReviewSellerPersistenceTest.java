package com.livecomerce.review.infrastructure.persistence;

import com.livecomerce.review.domain.Review;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs against the real (Flyway-migrated) PostgreSQL schema: reviews belong to the seller
 * ({@code reviews.seller_id NOT NULL}) and the store is optional, which only a real database
 * enforces. Users, stores, lives and orders are seeded through JDBC (they belong to other
 * modules); each test is rolled back ({@code @DataJpaTest} default).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(StoreOwnerRatingQuery.class)
class ReviewSellerPersistenceTest {

    @Autowired ReviewJpaRepository reviewRepository;
    @Autowired ReviewStoreOwnerRepository storeOwnerRepository;
    @Autowired ProductRatingJpaRepository productRatingRepository;
    @Autowired StoreOwnerRatingQuery storeOwnerRatingQuery;
    @Autowired JdbcTemplate jdbc;

    @Test
    void reviewOfAStoreLessSellersLiveOrder_persistsWithoutStore() {
        var sellerId = seedUser("SELLER");
        var buyerId  = seedUser("BUYER");
        var orderId  = seedLiveOrder(buyerId, sellerId, null);

        reviewRepository.saveAndFlush(Review.create(orderId, sellerId, null, buyerId, 5, 4, 5, 5, "Great", false));

        var loaded = reviewRepository.findById(orderId).orElseThrow();
        assertThat(loaded.getSellerId()).isEqualTo(sellerId);
        assertThat(loaded.getStoreId()).isNull();
    }

    @Test
    void schema_rejectsAReviewWithoutSeller() {
        var sellerId = seedUser("SELLER");
        var buyerId  = seedUser("BUYER");
        var orderId  = seedLiveOrder(buyerId, sellerId, null);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO reviews (order_id, buyer_id, description_accuracy_rating, packaging_condition_rating,
                                     delivery_timeliness_rating, seller_attention_rating, ranking_impact_score)
                VALUES (?, ?, 5, 5, 5, 5, 5.00)
                """, orderId, buyerId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findBySellerId_returnsAllOfTheSellersReviewsWithOrWithoutStore_newestFirst() {
        var sellerId = seedUser("SELLER");
        var storeId  = seedStore(sellerId);
        var older    = seedReview(sellerId, storeId, 5);
        var newer    = seedReview(sellerId, null, 3);
        seedReview(seedUser("SELLER"), null, 4); // another seller's review: never listed
        jdbc.update("UPDATE reviews SET created_at = NOW() - INTERVAL '1 day' WHERE order_id = ?", older.getOrderId());

        var page = reviewRepository.findBySellerId(sellerId,
                PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt")));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(Review::getOrderId)
                .containsExactly(newer.getOrderId(), older.getOrderId());
    }

    @Test
    void findBySellerId_whenSellerHasNoReviews_returnsAnEmptyPage() {
        var page = reviewRepository.findBySellerId(UUID.randomUUID(), PageRequest.of(0, 20));

        assertThat(page.getContent()).isEmpty();
    }

    @Test
    void storeOwnerLookup_resolvesTheStoresOwner_andNothingForAnUnknownStore() {
        var sellerId = seedUser("SELLER");
        var storeId  = seedStore(sellerId);

        assertThat(storeOwnerRepository.findOwnerId(storeId)).contains(sellerId);
        assertThat(storeOwnerRepository.findOwnerId(UUID.randomUUID())).isEmpty();
    }

    @Test
    void storeRating_isTheOwnersSellerRating_includingTheirStoreLessLiveReviews() {
        var ownerId = seedUser("SELLER");
        var storeId = seedStore(ownerId);
        seedReview(ownerId, storeId, 5);
        seedReview(ownerId, null, 3);
        var otherOwner = seedUser("SELLER");
        var storeWithoutReviews = seedStore(otherOwner);
        seedReview(seedUser("SELLER"), null, 1); // a store-less seller: never counted for any store

        var ratings = storeOwnerRatingQuery.loadByStoreIds(Set.of(storeId, storeWithoutReviews, UUID.randomUUID()));

        assertThat(ratings).containsOnlyKeys(storeId);
        assertThat(ratings.get(storeId).reviewCount()).isEqualTo(2);
        assertThat(ratings.get(storeId).averageRankingImpactScore()).isEqualTo(4.0);
    }

    @Test
    void aggregateBySellerIds_averagesAndCountsPerSeller() {
        var sellerA = seedUser("SELLER");
        var sellerB = seedUser("SELLER");
        seedReview(sellerA, null, 5);
        seedReview(sellerA, null, 4);
        seedReview(sellerB, null, 2);

        var rows = reviewRepository.aggregateBySellerIds(Set.of(sellerA, sellerB));

        assertThat(rows).containsExactlyInAnyOrder(
                new RatingAggregate(sellerA, 4.5, 2L),
                new RatingAggregate(sellerB, 2.0, 1L));
    }

    @Test
    void aggregateByProductIds_averagesAndCountsPerProduct() {
        var sellerId = seedUser("SELLER");
        var storeId  = seedStore(sellerId);
        var productA = seedProduct(storeId);
        var productB = seedProduct(storeId);
        seedProductRating(sellerId, storeId, productA, 5);
        seedProductRating(sellerId, storeId, productA, 2);
        seedProductRating(sellerId, storeId, productB, 4);

        var rows = productRatingRepository.aggregateByProductIds(Set.of(productA, productB));

        assertThat(rows).containsExactlyInAnyOrder(
                new RatingAggregate(productA, 3.5, 2L),
                new RatingAggregate(productB, 4.0, 1L));
    }

    @Test
    void countByStarBucket_bucketsEachReviewByItsRoundedOverallRating_inTheDatabase() {
        var sellerId = seedUser("SELLER");
        seedReview(sellerId, 5, 5, 5, 4);  // 4.75 -> 5.0 -> 5
        seedReview(sellerId, 5, 4, 4, 4);  // 4.25 -> 4.5 -> 5
        seedReview(sellerId, 4, 4, 4, 3);  // 3.75 -> 4.0 -> 4
        seedReview(sellerId, 3, 3, 3, 2);  // 2.75 -> 3.0 -> 3
        seedReview(sellerId, 3, 2, 2, 2);  // 2.25 -> 2.5 -> 3
        seedReview(sellerId, 2, 2, 1, 1);  // 1.5  -> 1.5 -> 2
        seedReview(sellerId, 1, 1, 1, 1);  // 1.0  -> 1.0 -> 1
        seedReview(seedUser("SELLER"), 1, 1, 1, 1); // another seller: never counted

        Map<Integer, Long> buckets = new HashMap<>();
        for (Object[] row : reviewRepository.countByStarBucket(sellerId)) {
            buckets.put(((Number) row[0]).intValue(), ((Number) row[1]).longValue());
        }

        assertThat(buckets).isEqualTo(Map.of(5, 2L, 4, 1L, 3, 2L, 2, 1L, 1, 1L));
    }

    @Test
    void countByStarBucket_agreesWithTheJavaRuleForEverySubRatingCombination() {
        var sellerId = seedUser("SELLER");
        Map<Integer, Long> expected = new HashMap<>();
        // the bucket only depends on the sum of the four sub-ratings: one review per possible sum (4..20)
        for (int sum = 4; sum <= 20; sum++) {
            int a = Math.min(5, sum - 3);
            int b = Math.min(5, sum - a - 2);
            int c = Math.min(5, sum - a - b - 1);
            int d = sum - a - b - c;
            seedReview(sellerId, a, b, c, d);
            int stars = com.livecomerce.review.domain.OverallRating.starBucket(
                    com.livecomerce.review.domain.OverallRating.of(a, b, c, d));
            expected.merge(stars, 1L, Long::sum);
        }

        Map<Integer, Long> buckets = new HashMap<>();
        for (Object[] row : reviewRepository.countByStarBucket(sellerId)) {
            buckets.put(((Number) row[0]).intValue(), ((Number) row[1]).longValue());
        }

        assertThat(buckets).isEqualTo(expected);
    }

    // --- seeding helpers ---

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

    private UUID seedLiveOrder(UUID buyerId, UUID sellerId, UUID storeId) {
        var liveId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lives (id, seller_id, title, status)
                VALUES (?, ?, 'Test live', 'LIVE')
                """, liveId, sellerId);
        var orderId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, buyer_id, live_id, store_id, seller_id, sales_channel, status)
                VALUES (?, ?, ?, ?, ?, 'LIVE', 'DELIVERED')
                """, orderId, buyerId, liveId, storeId, sellerId);
        return orderId;
    }

    private UUID seedProduct(UUID storeId) {
        var productId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO products (id, store_id, name, base_price)
                VALUES (?, ?, 'Test Product', 10.00)
                """, productId, storeId);
        return productId;
    }

    /** A review with one product rating; the order item is a variant-less live item, enough for the FK. */
    private void seedProductRating(UUID sellerId, UUID storeId, UUID productId, int rating) {
        var buyerId = seedUser("BUYER");
        var orderId = seedLiveOrder(buyerId, sellerId, storeId);
        var orderItemId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO order_items (id, order_id, product_name, unit_price, quantity, subtotal, status, item_type)
                VALUES (?, ?, 'Test Product', 10.00, 1, 10.00, 'PAID', 'HOT_PRODUCT')
                """, orderItemId, orderId);
        var review = Review.create(orderId, sellerId, storeId, buyerId, 5, 5, 5, 5, null, false);
        review.addProductRating(orderItemId, productId, rating);
        reviewRepository.saveAndFlush(review);
    }

    private Review seedReview(UUID sellerId, UUID storeId, int rating) {
        var buyerId = seedUser("BUYER");
        var orderId = seedLiveOrder(buyerId, sellerId, storeId);
        return reviewRepository.saveAndFlush(
                Review.create(orderId, sellerId, storeId, buyerId, rating, rating, rating, rating, null, false));
    }

    private void seedReview(UUID sellerId, int description, int packaging, int delivery, int attention) {
        var buyerId = seedUser("BUYER");
        var orderId = seedLiveOrder(buyerId, sellerId, null);
        reviewRepository.saveAndFlush(Review.create(orderId, sellerId, null, buyerId,
                description, packaging, delivery, attention, null, false));
    }
}
