package com.livecomerce.realtime.infrastructure.redis;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.livecomerce.realtime.PersonalNotice;
import com.livecomerce.realtime.PersonalNoticePublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * {@code PUBLISH}es each committed notice on {@value #CHANNEL}; every instance, this one included,
 * receives it through {@link RedisPersonalNoticeSubscriber} and writes it to the owner's local
 * connections. Pub/Sub has no replay: a notice published while an instance's subscription is down
 * is not lost, since it is in the database and a reconnecting client replays it.
 */
@Component
@Profile("!local")
class RedisPersonalNoticeAdapter implements PersonalNoticePublisher {

    static final String CHANNEL = "realtime:notices";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper        objectMapper;

    RedisPersonalNoticeAdapter(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper  = objectMapper;
    }

    @Override
    public void publish(PersonalNotice notice) {
        String json;
        try {
            json = objectMapper.writeValueAsString(notice);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize personal notice " + notice.id(), e);
        }
        redisTemplate.convertAndSend(CHANNEL, json);
    }
}
