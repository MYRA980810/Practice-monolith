package com.livecomerce.review.infrastructure.persistence;

import com.livecomerce.review.application.port.out.LoadStoreOwnerPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class ReviewStoreOwnerAdapter implements LoadStoreOwnerPort {

    private final ReviewStoreOwnerRepository storeOwnerRepository;

    @Override
    public Optional<UUID> loadOwnerId(UUID storeId) {
        return storeOwnerRepository.findOwnerId(storeId);
    }
}
