package com.livecomerce.live.infrastructure.persistence;

import com.livecomerce.seller.LoadSellerActiveLivePort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** The seller's active live for the seller directory (an id projection, not an entity). */
@Component
@RequiredArgsConstructor
class SellerActiveLiveAdapter implements LoadSellerActiveLivePort {

    private final LiveJpaRepository repository;

    @Override
    public Optional<UUID> loadActiveLiveId(UUID sellerId) {
        return repository.findActiveLiveIdBySellerId(sellerId);
    }
}
