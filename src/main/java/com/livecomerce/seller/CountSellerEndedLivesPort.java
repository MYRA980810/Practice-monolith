package com.livecomerce.seller;

import java.util.UUID;

/** Implemented by {@code live}. */
public interface CountSellerEndedLivesPort {

    /** Number of the seller's lives in status ENDED. */
    long countEndedLives(UUID sellerId);
}
