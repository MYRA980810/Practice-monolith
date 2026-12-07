package com.livecomerce.seller.infrastructure.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Every writer is an {@code INSERT ... ON CONFLICT (seller_id) DO UPDATE} that sets only its
 * owner's columns, so identity, live and rating syncs never overwrite each other and a first
 * write for an unseen seller creates the row. The {@code WHERE ... IS DISTINCT FROM} skips no-op
 * updates, so the returned row count says whether anything changed. EXCLUDED values are already
 * coerced to the column types (e.g. NUMERIC(6,4)), so equal values never count as a change.
 */
interface SellerDirectoryJpaRepository extends JpaRepository<SellerDirectoryRow, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO seller_directory (seller_id, display_name, avatar_url, search_text, eligible,
                                          seller_created_at, updated_at)
            VALUES (:sellerId, :displayName, :avatarUrl, :searchText, :eligible, :createdAt, now())
            ON CONFLICT (seller_id) DO UPDATE SET
                display_name      = EXCLUDED.display_name,
                avatar_url        = EXCLUDED.avatar_url,
                search_text       = EXCLUDED.search_text,
                eligible          = EXCLUDED.eligible,
                seller_created_at = EXCLUDED.seller_created_at,
                updated_at        = now()
            WHERE (seller_directory.display_name, seller_directory.avatar_url, seller_directory.search_text,
                   seller_directory.eligible, seller_directory.seller_created_at)
                  IS DISTINCT FROM
                  (EXCLUDED.display_name, EXCLUDED.avatar_url, EXCLUDED.search_text,
                   EXCLUDED.eligible, EXCLUDED.seller_created_at)
            """, nativeQuery = true)
    int upsertIdentity(@Param("sellerId") UUID sellerId, @Param("displayName") String displayName,
                        @Param("avatarUrl") String avatarUrl, @Param("searchText") String searchText,
                        @Param("eligible") boolean eligible, @Param("createdAt") OffsetDateTime createdAt);

    @Modifying
    @Query(value = """
            INSERT INTO seller_directory (seller_id, live_id, updated_at)
            VALUES (:sellerId, :liveId, now())
            ON CONFLICT (seller_id) DO UPDATE SET
                live_id    = EXCLUDED.live_id,
                updated_at = now()
            WHERE seller_directory.live_id IS DISTINCT FROM EXCLUDED.live_id
            """, nativeQuery = true)
    int upsertLive(@Param("sellerId") UUID sellerId, @Param("liveId") UUID liveId);

    @Modifying
    @Query(value = """
            INSERT INTO seller_directory (seller_id, average_rating, review_count, updated_at)
            VALUES (:sellerId, :average, :count, now())
            ON CONFLICT (seller_id) DO UPDATE SET
                average_rating = EXCLUDED.average_rating,
                review_count   = EXCLUDED.review_count,
                updated_at     = now()
            WHERE (seller_directory.average_rating, seller_directory.review_count)
                  IS DISTINCT FROM (EXCLUDED.average_rating, EXCLUDED.review_count)
            """, nativeQuery = true)
    int upsertRating(@Param("sellerId") UUID sellerId, @Param("average") BigDecimal average,
                      @Param("count") long count);

    @Modifying
    @Query(value = "UPDATE seller_directory SET eligible = FALSE, updated_at = now() WHERE seller_id = :sellerId AND eligible",
            nativeQuery = true)
    int markIneligible(@Param("sellerId") UUID sellerId);

    /**
     * Transaction-scoped advisory lock on {@code (scope, hash of the seller id)}. A hash collision
     * only serializes two unrelated sellers. The void function is selected FROM so the query
     * returns a row.
     */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(:scope, hashtext(CAST(:sellerId AS text)))",
            nativeQuery = true)
    int lockForSync(@Param("scope") int scope, @Param("sellerId") UUID sellerId);

    /**
     * The order matches idx_seller_directory_listing. {@code pattern} is a LIKE pattern whose
     * wildcards in the user's term were already escaped with a backslash.
     */
    @Query(value = """
            SELECT * FROM seller_directory
            WHERE eligible AND search_text LIKE :pattern ESCAPE '\\'
            ORDER BY (live_id IS NOT NULL) DESC, average_rating DESC NULLS LAST, review_count DESC,
                     seller_created_at DESC, seller_id DESC
            """,
            countQuery = "SELECT COUNT(*) FROM seller_directory WHERE eligible AND search_text LIKE :pattern ESCAPE '\\'",
            nativeQuery = true)
    Page<SellerDirectoryRow> searchEligible(@Param("pattern") String pattern, Pageable pageable);
}
