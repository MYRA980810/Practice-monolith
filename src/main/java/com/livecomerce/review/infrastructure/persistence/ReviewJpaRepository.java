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

    @Query("""
            SELECT DISTINCT r FROM Review r
            JOIN r.productRatings pr
            WHERE pr.productId = :productId
            """)
    Page<Review> findByProductId(@Param("productId") UUID productId, Pageable pageable);
}
