package com.livecomerce.seller.infrastructure.persistence;

import com.livecomerce.seller.domain.SellerFollow;
import com.livecomerce.seller.domain.SellerFollowId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface SellerFollowJpaRepository extends JpaRepository<SellerFollow, SellerFollowId> {

    /**
     * Race-safe idempotent insert: a duplicate (follower, seller) is skipped by the database instead
     * of raising a constraint violation, so the transaction is never marked rollback-only.
     *
     * @return 1 when the follow was inserted, 0 when it already existed
     */
    @Modifying
    @Query(value = """
            INSERT INTO seller_follows (follower_id, seller_id)
            VALUES (:followerId, :sellerId)
            ON CONFLICT (follower_id, seller_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("followerId") UUID followerId, @Param("sellerId") UUID sellerId);

    @Modifying
    @Query("DELETE FROM SellerFollow f WHERE f.followerId = :followerId AND f.sellerId = :sellerId")
    int deleteByFollowerIdAndSellerId(@Param("followerId") UUID followerId, @Param("sellerId") UUID sellerId);

    boolean existsByFollowerIdAndSellerId(UUID followerId, UUID sellerId);

    long countBySellerId(UUID sellerId);

    @Query("SELECT f.sellerId, COUNT(f) FROM SellerFollow f WHERE f.sellerId IN :sellerIds GROUP BY f.sellerId")
    List<Object[]> countBySellerIds(@Param("sellerIds") Collection<UUID> sellerIds);

    @Query("SELECT f.followerId FROM SellerFollow f WHERE f.sellerId = :sellerId")
    List<UUID> findFollowerIds(@Param("sellerId") UUID sellerId);

    /** Callers pass an unsorted Pageable; the order is fixed here so pages are stable. */
    @Query(value = "SELECT f FROM SellerFollow f WHERE f.sellerId = :sellerId ORDER BY f.createdAt DESC, f.followerId DESC",
           countQuery = "SELECT COUNT(f) FROM SellerFollow f WHERE f.sellerId = :sellerId")
    Page<SellerFollow> findFollowers(@Param("sellerId") UUID sellerId, Pageable pageable);

    @Query(value = "SELECT f FROM SellerFollow f WHERE f.followerId = :followerId ORDER BY f.createdAt DESC, f.sellerId DESC",
           countQuery = "SELECT COUNT(f) FROM SellerFollow f WHERE f.followerId = :followerId")
    Page<SellerFollow> findFollowed(@Param("followerId") UUID followerId, Pageable pageable);
}
