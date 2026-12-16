package com.livecomerce.realtime.infrastructure.redis;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.livecomerce.realtime.PersonalNotice;
import com.livecomerce.realtime.application.port.in.DeliverPersonalNoticeUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Receives every notice published on {@value RedisPersonalNoticeAdapter#CHANNEL} and hands it to
 * the local connection registry, which keeps only the owner's connections. A malformed message is
 * logged and dropped: throwing would only reach the listener container, which logs it too.
 *
 * <p>Decimals are read as {@code BigDecimal} so an amount keeps its scale ({@code 398.00}) across
 * the round trip, as it does for the instance that created the notice.
 */
@Component
@Profile("!local")
class RedisPersonalNoticeSubscriber implements MessageListener {

    private static final Logger log = LoggerFactory.getLogger(RedisPersonalNoticeSubscriber.class);

    private final ObjectReader                 reader;
    private final DeliverPersonalNoticeUseCase sink;

    RedisPersonalNoticeSubscriber(ObjectMapper objectMapper, DeliverPersonalNoticeUseCase sink) {
        this.reader = objectMapper.readerFor(PersonalNotice.class).with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
        this.sink   = sink;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        PersonalNotice notice;
        try {
            notice = reader.readValue(new String(message.getBody(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.warn("Dropping malformed personal notice message: {}", e.getMessage());
            return;
        }
        if (notice == null || notice.userId() == null || notice.id() == null) {
            log.warn("Dropping personal notice message without owner or id");
            return;
        }
        try {
            sink.deliverNotice(notice);
        } catch (RuntimeException e) {
            log.warn("Personal notice {} not delivered: {}", notice.id(), e.getMessage());
        }
    }
}
