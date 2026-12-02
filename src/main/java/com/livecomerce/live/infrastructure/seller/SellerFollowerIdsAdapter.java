package com.livecomerce.live.infrastructure.seller;

import com.livecomerce.live.application.port.out.LoadSellerFollowerIdsPort;
import com.livecomerce.seller.SellerFollowApi;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Follower ids come from the {@code seller} module's public API. {@code live} already depends on
 * {@code seller} (it implements {@code CountSellerEndedLivesPort}), so this adds no new module
 * dependency; the opposite direction (seller implementing a live-owned port) would be a cycle.
 */
@Component
@RequiredArgsConstructor
class SellerFollowerIdsAdapter implements LoadSellerFollowerIdsPort {

    private final SellerFollowApi sellerFollowApi;

    @Override
    public List<UUID> loadFollowerIds(UUID sellerId) {
        return sellerFollowApi.loadFollowerIds(sellerId);
    }
}
