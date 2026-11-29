package com.livecomerce.review.infrastructure.persistence;

import com.livecomerce.review.domain.ProductRating;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface ProductRatingJpaRepository extends JpaRepository<ProductRating, UUID> {

    @Query("""
            SELECT new com.livecomerce.review.infrastructure.persistence.RatingAggregate(
                       pr.productId, AVG(pr.rating), COUNT(pr))
            FROM ProductRating pr
            WHERE pr.productId IN :productIds
            GROUP BY pr.productId
            """)
    List<RatingAggregate> aggregateByProductIds(@Param("productIds") Collection<UUID> productIds);
}
