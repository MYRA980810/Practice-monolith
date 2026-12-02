package com.livecomerce.live.infrastructure.persistence;

import com.livecomerce.live.LoadLiveTitlesPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class LiveTitlesAdapter implements LoadLiveTitlesPort {

    private final LiveJpaRepository repository;

    @Override
    public Map<UUID, String> loadTitles(Collection<UUID> liveIds) {
        if (liveIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> titles = new HashMap<>();
        for (Object[] row : repository.findTitlesByIdIn(liveIds)) {
            titles.put((UUID) row[0], (String) row[1]);
        }
        return titles;
    }
}
