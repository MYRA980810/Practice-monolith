package com.livecomerce.realtime.infrastructure.redis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.livecomerce.realtime.PersonalNotice;
import com.livecomerce.realtime.application.port.in.DeliverPersonalNoticeUseCase;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two listener containers on one Redis stand for two instances: a notice published through the
 * adapter reaches the sink of every one of them, and a malformed message never ends a subscription.
 */
@Testcontainers
class RedisPersonalNoticeAdapterIntegrationTest {

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    static LettuceConnectionFactory connectionFactory;
    static StringRedisTemplate      redisTemplate;

    final ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json()
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();

    final BlockingQueue<PersonalNotice> instanceA = new LinkedBlockingQueue<>();
    final BlockingQueue<PersonalNotice> instanceB = new LinkedBlockingQueue<>();
    RedisMessageListenerContainer containerA;
    RedisMessageListenerContainer containerB;
    RedisPersonalNoticeAdapter adapter;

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
        containerA = listenerContainer(instanceA::add);
        containerB = listenerContainer(instanceB::add);
        adapter = new RedisPersonalNoticeAdapter(redisTemplate, objectMapper);
    }

    @AfterEach
    void tearDown() throws Exception {
        containerA.destroy();
        containerB.destroy();
    }

    private RedisMessageListenerContainer listenerContainer(DeliverPersonalNoticeUseCase sink) {
        // Built by the production bean method, so the tests exercise the container the app runs.
        var container = new RealtimeRedisConfig().personalNoticeListenerContainer(
                connectionFactory, new RedisPersonalNoticeSubscriber(objectMapper, sink));
        container.afterPropertiesSet();
        container.start(); // blocks until the subscription is registered
        return container;
    }

    private static PersonalNotice notice(long seq) {
        return new PersonalNotice(UUID.randomUUID(), UUID.randomUUID(), seq, "order-confirmed", UUID.randomUUID(),
                OffsetDateTime.parse("2026-12-13T18:00:00.123-07:00"), false,
                Map.of("type", "order-confirmed", "quantity", 2, "totalAmount", new BigDecimal("398.00")));
    }

    private static PersonalNotice next(BlockingQueue<PersonalNotice> queue) throws InterruptedException {
        var notice = queue.poll(5, TimeUnit.SECONDS);
        assertThat(notice).as("notice delivered to the instance").isNotNull();
        return notice;
    }

    @Test
    void publish_reachesTheConnectionsOfEveryInstance_withTheSameNotice() throws Exception {
        var sent = notice(42L);

        adapter.publish(sent);

        var onA = next(instanceA);
        var onB = next(instanceB);
        assertThat(onA).isEqualTo(onB);
        assertThat(onA.userId()).isEqualTo(sent.userId());
        assertThat(onA.id()).isEqualTo(sent.id());
        assertThat(onA.seq()).isEqualTo(42L);
        assertThat(onA.createdAt().toInstant()).isEqualTo(sent.createdAt().toInstant());
        assertThat(onA.payload()).containsEntry("type", "order-confirmed").containsEntry("quantity", 2);
    }

    /** R3: the amount keeps its scale across the Pub/Sub round trip (398.00, not 398.0). */
    @Test
    void publish_keepsTheScaleOfDecimalAmounts() throws Exception {
        adapter.publish(notice(1L));

        var total = next(instanceA).payload().get("totalAmount");
        assertThat(total).isInstanceOf(BigDecimal.class).hasToString("398.00");
    }

    /**
     * Many notices published in one pipelined burst arrive together, which makes any out-of-order
     * dispatch show up on either instance.
     */
    @Test
    void publish_keepsArrivalOrderPerSubscriber() throws Exception {
        var count = 200;
        redisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            public <K, V> Object execute(RedisOperations<K, V> operations) {
                for (long seq = 1; seq <= count; seq++) {
                    adapter.publish(notice(seq)); // bound to the pipelined connection
                }
                return null;
            }
        });

        var expected = LongStream.rangeClosed(1, count).boxed().toList();
        assertThat(seqs(instanceA, count)).as("order on instance A").isEqualTo(expected);
        assertThat(seqs(instanceB, count)).as("order on instance B").isEqualTo(expected);
    }

    private static List<Long> seqs(BlockingQueue<PersonalNotice> queue, int count) throws InterruptedException {
        var seqs = new ArrayList<Long>(count);
        for (int i = 0; i < count; i++) {
            seqs.add(next(queue).seq());
        }
        return seqs;
    }

    @Test
    void malformedMessage_isDropped_andTheSubscriptionKeepsWorking() throws Exception {
        redisTemplate.convertAndSend(RedisPersonalNoticeAdapter.CHANNEL, "not json");
        redisTemplate.convertAndSend(RedisPersonalNoticeAdapter.CHANNEL, "{\"userId\":\"nope\"}");
        adapter.publish(notice(7L));

        assertThat(next(instanceA).seq()).isEqualTo(7L);
        assertThat(next(instanceB).seq()).isEqualTo(7L);
        assertThat(instanceA).isEmpty();
    }
}
