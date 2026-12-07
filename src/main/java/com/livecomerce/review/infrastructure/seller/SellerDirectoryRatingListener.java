package com.livecomerce.review.infrastructure.seller;

import com.livecomerce.review.ReviewSubmittedEvent;
import com.livecomerce.seller.SellerDirectoryApi;
import lombok.RequiredArgsConstructor;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Keeps the seller directory's rating columns current. {@link SellerDirectoryApi#syncRating}
 * re-reads the seller's aggregate itself (through {@code SellerProfileRatingAdapter}, the same
 * formula as the public profile), so the event only names the seller. Reviews are never edited or
 * deleted, so submission is the only change. Failures propagate so the Modulith event publication
 * stays incomplete and can be resubmitted.
 */
@Component
@RequiredArgsConstructor
class SellerDirectoryRatingListener {

    private final SellerDirectoryApi sellerDirectoryApi;

    @ApplicationModuleListener
    void on(ReviewSubmittedEvent event) {
        sellerDirectoryApi.syncRating(event.sellerId());
    }
}
