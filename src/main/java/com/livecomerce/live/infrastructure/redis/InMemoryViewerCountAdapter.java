package com.livecomerce.live.infrastructure.redis;

import com.livecomerce.live.application.port.out.ViewerCountPort;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Component
@Profile("local")
class InMemoryViewerCountAdapter implements ViewerCountPort {

    private static final long HEARTBEAT_TTL_SECONDS = 30L;

    private final ConcurrentHashMap<UUID, ConcurrentHashMap<String, Instant>> heartbeats = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, AtomicLong> lastBroadcast = new ConcurrentHashMap<>();

    @Override
    public long get(UUID liveId) {
        var viewers = heartbeats.get(liveId);
        if (viewers == null) return 0L;
        Instant cutoff = Instant.now().minusSeconds(HEARTBEAT_TTL_SECONDS);
        return viewers.values().stream().filter(seenAt -> !seenAt.isBefore(cutoff)).count();
    }

    @Override
    public Map<UUID, Long> getAll(Collection<UUID> liveIds) {
        Map<UUID, Long> counts = new HashMap<>();
        liveIds.forEach(liveId -> counts.put(liveId, get(liveId)));
        return counts;
    }

    @Override
    public long heartbeat(UUID liveId, String viewerId) {
        var viewers = heartbeats.computeIfAbsent(liveId, k -> new ConcurrentHashMap<>());
        viewers.put(viewerId, Instant.now());

        Instant cutoff = Instant.now().minusSeconds(HEARTBEAT_TTL_SECONDS);
        viewers.values().removeIf(seenAt -> seenAt.isBefore(cutoff));

        return viewers.size();
    }

    @Override
    public boolean shouldBroadcast(UUID liveId, long count) {
        var previous = lastBroadcast.computeIfAbsent(liveId, k -> new AtomicLong(-1));
        return previous.getAndSet(count) != count;
    }

    @Override
    public void resetLastBroadcast(UUID liveId, long count) {
        var previous = lastBroadcast.get(liveId);
        if (previous != null) {
            previous.compareAndSet(count, -1);
        }
    }
}
