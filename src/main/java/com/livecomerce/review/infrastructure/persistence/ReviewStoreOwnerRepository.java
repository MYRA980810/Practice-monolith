package com.livecomerce.review.infrastructure.persistence;

import com.livecomerce.review.domain.Review;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read-only store → owner (seller) lookup against the shared {@code stores} table, so the
 * review module can show a store its owner's reviews without importing {@code store}'s
 * domain (which would close a module cycle: {@code review} already implements
 * {@code store}'s rating port). Native query reusing {@link Review} purely as the generic
 * carrier, same established pattern as {@link ReviewBuyerNameRepository}.
 */
interface ReviewStoreOwnerRepository extends JpaRepository<Review, UUID> {

    @Query(value = "SELECT user_id FROM stores WHERE id = :storeId", nativeQuery = true)
    Optional<UUID> findOwnerId(@Param("storeId") UUID storeId);

    /** Rows of {@code [storeId, ownerId]}; unknown store ids are simply absent. */
    @Query(value = "SELECT id, user_id FROM stores WHERE id IN (:storeIds)", nativeQuery = true)
    List<Object[]> findOwnerIdsByStoreIds(@Param("storeIds") Collection<UUID> storeIds);
}
