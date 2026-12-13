package com.livecomerce.live.infrastructure.redis;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Viewer counts read by the feed ({@code get}/{@code getAll}) must reflect client heartbeats. */
@Testcontainers
class RedisViewerCountAdapterIntegrationTest {

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    static LettuceConnectionFactory connectionFactory;
    static StringRedisTemplate      redisTemplate;

    RedisViewerCountAdapter adapter;

    @BeforeAll
    static void connect() {
        connectionFactory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)));
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();
        redisTemplate = new StringRedisTemplate(connectionFactory);
    }

    @AfterAll
    static void disconnect() {
        connectionFactory.destroy();
    }

    @BeforeEach
    void setUp() {
        redisTemplate.getRequiredConnectionFactory().getConnection().serverCommands().flushAll();
        adapter = new RedisViewerCountAdapter(redisTemplate);
    }

    @Test
    void get_returnsDistinctHeartbeatingViewers() {
        var liveId = UUID.randomUUID();
        adapter.heartbeat(liveId, "viewer-1");
        adapter.heartbeat(liveId, "viewer-2");
        adapter.heartbeat(liveId, "viewer-1");

        assertThat(adapter.get(liveId)).isEqualTo(2L);
    }

    @Test
    void get_noHeartbeats_returnsZero() {
        assertThat(adapter.get(UUID.randomUUID())).isZero();
    }

    @Test
    void get_ignoresViewersWhoseLastHeartbeatExpired() {
        var liveId = UUID.randomUUID();
        adapter.heartbeat(liveId, "viewer-1");
        long expired = System.currentTimeMillis() - 60_000L;
        redisTemplate.opsForZSet().add("live:" + liveId + ":viewers:heartbeat", "gone", expired);

        assertThat(adapter.get(liveId)).isEqualTo(1L);
    }

    @Test
    void getAll_returnsHeartbeatCountPerLive_zeroWhenNone() {
        var busy  = UUID.randomUUID();
        var quiet = UUID.randomUUID();
        var idle  = UUID.randomUUID();
        adapter.heartbeat(busy, "viewer-1");
        adapter.heartbeat(busy, "viewer-2");
        adapter.heartbeat(quiet, "viewer-1");

        assertThat(adapter.getAll(List.of(busy, quiet, idle)))
                .isEqualTo(Map.of(busy, 2L, quiet, 1L, idle, 0L));
    }
}
