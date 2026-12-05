package com.livecomerce.seller.application.query;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** One listed seller; {@code liveId} is null when not live, {@code averageRating} when unrated. */
public record SellerDirectoryEntry(UUID sellerId, String displayName, String avatarUrl, UUID liveId,
                                   BigDecimal averageRating, long reviewCount, OffsetDateTime createdAt) {}
