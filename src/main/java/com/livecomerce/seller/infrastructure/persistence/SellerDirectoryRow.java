package com.livecomerce.seller.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Read-only mapping of {@code seller_directory}: rows are written only by the native partial
 * upserts of {@link SellerDirectoryJpaRepository}, never through {@code save}.
 */
@Entity
@Table(name = "seller_directory")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class SellerDirectoryRow {

    @Id
    @Column(name = "seller_id", updatable = false, insertable = false)
    private UUID sellerId;

    @Column(name = "display_name", insertable = false, updatable = false)
    private String displayName;

    @Column(name = "avatar_url", insertable = false, updatable = false)
    private String avatarUrl;

    @Column(name = "live_id", insertable = false, updatable = false)
    private UUID liveId;

    @Column(name = "average_rating", insertable = false, updatable = false)
    private BigDecimal averageRating;

    @Column(name = "review_count", insertable = false, updatable = false)
    private long reviewCount;

    @Column(name = "seller_created_at", insertable = false, updatable = false)
    private OffsetDateTime sellerCreatedAt;
}
