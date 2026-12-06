package com.livecomerce.seller.application.port.out;

import com.livecomerce.seller.application.query.SellerDirectoryEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public interface SellerDirectoryPort {

    record Identity(UUID sellerId, String displayName, String avatarUrl, String searchText,
                    boolean eligible, OffsetDateTime createdAt) {}

    /** Independent per-seller locks: live and rating syncs write different columns. */
    enum SyncScope { LIVE, RATING }

    /**
     * Blocks until the current transaction holds the seller's lock for {@code scope}; it is released
     * when that transaction ends. Must run inside a transaction.
     */
    void lockForSync(UUID sellerId, SyncScope scope);

    /** Partial upsert: touches only the identity columns of the row. */
    void upsertIdentity(Identity identity);

    /** Partial upsert: touches only the live column of the row. */
    void upsertLive(UUID sellerId, UUID activeLiveId);

    /** Partial upsert: touches only the rating columns of the row. */
    void upsertRating(UUID sellerId, BigDecimal average, long count);

    /**
     * Eligible sellers only, in the fixed listing order (live first, rating desc with unrated last,
     * review count desc, newest first, id); the client sort is ignored.
     *
     * @param normalizedQuery already normalized with {@code SellerSearchText}; null or empty = no filter
     */
    Page<SellerDirectoryEntry> search(String normalizedQuery, Pageable pageable);
}
