package com.livecomerce.seller;

import java.util.Optional;
import java.util.UUID;

/** Implemented by {@code review}: the per-seller rating aggregate. */
public interface LoadSellerRatingPort {

    record SellerRating(double averageRating, long reviewCount) {}

    /** Empty when the seller has no reviews. */
    Optional<SellerRating> loadRating(UUID sellerId);
}
