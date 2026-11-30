package com.livecomerce.order.infrastructure.persistence;

import com.livecomerce.order.application.port.out.LoadLiveProductImagePort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class LiveProductImagePersistenceAdapter implements LoadLiveProductImagePort {

    private final LiveProductImageReadRepository repository;

    @Override
    public Map<UUID, String> findImageUrls(UUID liveId, Collection<UUID> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> result = new HashMap<>();
        for (Object[] row : repository.findImageUrlsByLiveAndProductIds(liveId, productIds)) {
            result.put((UUID) row[0], (String) row[1]);
        }
        return result;
    }

    /**
     * {@code liveIds x productIds} may match a product of another live on the page: harmless,
     * since each order only reads the entries of its own live.
     */
    @Override
    public Map<UUID, Map<UUID, String>> findImageUrlsByLive(Collection<UUID> liveIds, Collection<UUID> productIds) {
        if (liveIds.isEmpty() || productIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Map<UUID, String>> result = new HashMap<>();
        for (Object[] row : repository.findImageUrlsByLivesAndProductIds(liveIds, productIds)) {
            if (row[2] != null) {
                result.computeIfAbsent((UUID) row[0], liveId -> new HashMap<>()).put((UUID) row[1], (String) row[2]);
            }
        }
        return result;
    }
}
