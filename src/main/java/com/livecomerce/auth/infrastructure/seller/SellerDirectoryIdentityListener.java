package com.livecomerce.auth.infrastructure.seller;

import com.livecomerce.auth.domain.SellerIdentityChangedEvent;
import com.livecomerce.seller.SellerDirectoryApi;
import lombok.RequiredArgsConstructor;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Keeps the seller directory's identity columns current. {@link SellerDirectoryApi#syncIdentity}
 * re-reads the user itself (through {@code SellerDirectoryIdentityAdapter}) under the seller's lock,
 * so the event only names the seller. Failures propagate so the Modulith event publication stays
 * incomplete; changes made directly in the database (deactivations) and lost publications are
 * healed by the daily directory reconciliation.
 */
@Component
@RequiredArgsConstructor
class SellerDirectoryIdentityListener {

    private final SellerDirectoryApi sellerDirectoryApi;

    @ApplicationModuleListener
    void on(SellerIdentityChangedEvent event) {
        sellerDirectoryApi.syncIdentity(event.sellerId());
    }
}
