package com.livecomerce.realtime.infrastructure.redis;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.livecomerce.realtime.PersonalNotice;
import com.livecomerce.realtime.application.port.in.DeliverPersonalNoticeUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.connection.DefaultMessage;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RedisPersonalNoticeSubscriberTest {

    @Mock DeliverPersonalNoticeUseCase sink;

    final com.fasterxml.jackson.databind.ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json()
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();

    RedisPersonalNoticeSubscriber subscriber;

    @BeforeEach
    void setUp() {
        subscriber = new RedisPersonalNoticeSubscriber(objectMapper, sink);
    }

    private static DefaultMessage message(String body) {
        return new DefaultMessage("realtime:notices".getBytes(StandardCharsets.UTF_8),
                body.getBytes(StandardCharsets.UTF_8));
    }

    private static final String VALID = "{\"userId\":\"%s\",\"id\":\"%s\",\"seq\":9,\"type\":\"live-started\","
            + "\"liveId\":null,\"createdAt\":\"2026-12-13T18:00:00.123-07:00\",\"read\":false,"
            + "\"payload\":{\"type\":\"live-started\"}}";

    @Test
    void onMessage_validNotice_isDeserializedAndDelivered() {
        var userId = UUID.randomUUID();
        var id = UUID.randomUUID();

        subscriber.onMessage(message(VALID.formatted(userId, id)), null);

        var captor = ArgumentCaptor.forClass(PersonalNotice.class);
        verify(sink).deliverNotice(captor.capture());
        assertThat(captor.getValue().userId()).isEqualTo(userId);
        assertThat(captor.getValue().id()).isEqualTo(id);
        assertThat(captor.getValue().seq()).isEqualTo(9L);
        assertThat(captor.getValue().liveId()).isNull();
        assertThat(captor.getValue().payload()).containsEntry("type", "live-started");
    }

    @Test
    void onMessage_malformedJson_isDroppedWithoutThrowing() {
        assertThatCode(() -> subscriber.onMessage(message("not json"), null)).doesNotThrowAnyException();

        verify(sink, never()).deliverNotice(any());
    }

    @Test
    void onMessage_wrongShape_isDroppedWithoutThrowing() {
        assertThatCode(() -> subscriber.onMessage(message("{\"userId\":\"nope\",\"seq\":\"x\"}"), null))
                .doesNotThrowAnyException();

        verify(sink, never()).deliverNotice(any());
    }

    @Test
    void onMessage_noticeWithoutOwnerOrId_isDropped() {
        subscriber.onMessage(message("{\"seq\":3,\"type\":\"live-started\",\"payload\":{}}"), null);

        verify(sink, never()).deliverNotice(any());
    }

    @Test
    void onMessage_sinkFails_isContainedSoTheSubscriptionSurvives() {
        doThrow(new IllegalStateException("boom")).when(sink).deliverNotice(any());

        assertThatCode(() -> subscriber.onMessage(message(VALID.formatted(UUID.randomUUID(), UUID.randomUUID())), null))
                .doesNotThrowAnyException();
    }
}
