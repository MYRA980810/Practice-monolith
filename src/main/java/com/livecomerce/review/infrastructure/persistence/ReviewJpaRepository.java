package com.livecomerce.review.infrastructure.persistence;

import com.livecomerce.review.domain.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface ReviewJpaRepository extends JpaRepository<Review, UUID> {

    Page<Review> findBySellerId(UUID sellerId, Pageable pageable);

    @Query("""
            SELECT new com.livecomerce.review.infrastructure.persistence.RatingAggregate(
                       r.sellerId, AVG(r.rankingImpactScore), COUNT(r))
            FROM Review r
            WHERE r.sellerId IN :sellerIds
            GROUP BY r.sellerId
            """)
    List<RatingAggregate> aggregateBySellerIds(@Param("sellerIds") Collection<UUID> sellerIds);

    /**
     * Rows of {@code [stars, count]} for the seller's reviews. SQL twin of
     * {@code OverallRating.starBucket(OverallRating.of(...))}: {@code sum / 2.0} is the average
     * doubled, the inner ROUND gives the overall rating in halves and the outer one its star.
     * PostgreSQL's ROUND(numeric) rounds half away from zero, i.e. HALF_UP for these positive values.
     */
    @Query(value = """
            SELECT CAST(ROUND(ROUND((description_accuracy_rating + packaging_condition_rating
                                     + delivery_timeliness_rating + seller_attention_rating) / 2.0) / 2.0)
                        AS INTEGER) AS stars,
                   COUNT(*) AS review_count
            FROM reviews
            WHERE seller_id = :sellerId
            GROUP BY stars
            """, nativeQuery = true)
    List<Object[]> countByStarBucket(@Param("sellerId") UUID sellerId);

    @Query("""
            SELECT DISTINCT r FROM Review r
            JOIN r.productRatings pr
            WHERE pr.productId = :productId
            """)
    Page<Review> findByProductId(@Param("productId") UUID productId, Pageable pageable);
}
