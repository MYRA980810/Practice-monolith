package com.livecomerce.live.infrastructure.redis;

import com.livecomerce.live.application.port.out.ViewerCountPort;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@Profile("!local")
@RequiredArgsConstructor
class RedisViewerCountAdapter implements ViewerCountPort {

    private static final long HEARTBEAT_TTL_MILLIS = 30_000L;

    private static final RedisScript<Long> DELETE_IF_EQUALS = new DefaultRedisScript<>(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redisTemplate;

    @Override
    public long increment(UUID liveId) {
        Long result = redisTemplate.opsForValue().increment(key(liveId));
        return result == null ? 0L : result;
    }

    @Override
    public long decrement(UUID liveId) {
        Long result = redisTemplate.opsForValue().decrement(key(liveId));
        if (result == null || result < 0) {
            redisTemplate.opsForValue().set(key(liveId), "0");
            return 0L;
        }
        return result;
    }

    /** Distinct viewers whose last heartbeat is still within the TTL window. */
    @Override
    public long get(UUID liveId) {
        Long count = redisTemplate.opsForZSet()
                .count(heartbeatKey(liveId), activeSince(), Double.POSITIVE_INFINITY);
        return count == null ? 0L : count;
    }

    @Override
    public Map<UUID, Long> getAll(Collection<UUID> liveIds) {
        if (liveIds.isEmpty()) return Map.of();
        List<UUID> ids = List.copyOf(liveIds);
        double min = activeSince();
        List<Object> results = redisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            @SuppressWarnings("unchecked")
            public <K, V> Object execute(RedisOperations<K, V> operations) {
                var zSet = ((RedisOperations<String, String>) operations).opsForZSet();
                ids.forEach(id -> zSet.count(heartbeatKey(id), min, Double.POSITIVE_INFINITY));
                return null;
            }
        });
        Map<UUID, Long> counts = new HashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            Object value = results == null || i >= results.size() ? null : results.get(i);
            counts.put(ids.get(i), value instanceof Number n ? n.longValue() : 0L);
        }
        return counts;
    }

    private static double activeSince() {
        return System.currentTimeMillis() - HEARTBEAT_TTL_MILLIS;
    }

    @Override
    public long heartbeat(UUID liveId, String viewerId) {
        String key = heartbeatKey(liveId);
        long now = System.currentTimeMillis();

        redisTemplate.opsForZSet().add(key, viewerId, now);
        redisTemplate.opsForZSet().removeRangeByScore(key, 0, now - HEARTBEAT_TTL_MILLIS);
        redisTemplate.expire(key, Duration.ofSeconds(120));

        Long count = redisTemplate.opsForZSet().zCard(key);
        return count == null ? 0L : count;
    }

    private static String key(UUID liveId) {
        return "live:" + liveId + ":viewers";
    }

    private static String heartbeatKey(UUID liveId) {
        return "live:" + liveId + ":viewers:heartbeat";
    }

    @Override
    public boolean shouldBroadcast(UUID liveId, long count) {
        String key = lastBroadcastKey(liveId);
        String previous = redisTemplate.opsForValue().getAndSet(key, String.valueOf(count));
        redisTemplate.expire(key, Duration.ofSeconds(120));
        return previous == null || !previous.equals(String.valueOf(count));
    }

    @Override
    public void resetLastBroadcast(UUID liveId, long count) {
        redisTemplate.execute(DELETE_IF_EQUALS, List.of(lastBroadcastKey(liveId)), String.valueOf(count));
    }

    private static String lastBroadcastKey(UUID liveId) {
        return "live:" + liveId + ":viewers:last-broadcast";
    }
}
