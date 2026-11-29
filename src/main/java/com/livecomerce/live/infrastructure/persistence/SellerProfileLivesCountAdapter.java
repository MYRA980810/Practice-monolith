package com.livecomerce.live.infrastructure.persistence;

import com.livecomerce.live.domain.LiveStatus;
import com.livecomerce.seller.CountSellerEndedLivesPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Number of the seller's finished (ENDED) lives for the public profile; cancelled ones never aired. */
@Component
@RequiredArgsConstructor
class SellerProfileLivesCountAdapter implements CountSellerEndedLivesPort {

    private final LiveJpaRepository repository;

    @Override
    public long countEndedLives(UUID sellerId) {
        return repository.countBySellerIdAndStatus(sellerId, LiveStatus.ENDED);
    }
}
