package com.livecomerce.seller.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A buyer following a seller account. Read-only mapping: rows are inserted with a native
 * {@code INSERT ... ON CONFLICT DO NOTHING} (see the persistence adapter), never through
 * {@code save}.
 */
@Entity
@Table(name = "seller_follows")
@IdClass(SellerFollowId.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SellerFollow {

    @Id
    @Column(name = "follower_id")
    private UUID followerId;

    @Id
    @Column(name = "seller_id")
    private UUID sellerId;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private OffsetDateTime createdAt;
}
