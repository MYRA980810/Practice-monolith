package com.livecomerce.live.infrastructure.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.livecomerce.live.application.LiveFeedCard;
import com.livecomerce.live.application.LiveFeedEvent;
import com.livecomerce.live.application.port.out.LoadLivePort.CategoryLiveCount;
import com.livecomerce.realtime.FeedFrame;
import com.livecomerce.realtime.FeedFrameSink;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Feed events reach the unified stream with the same {@code data:} JSON as the legacy stream. */
class RealtimeFeedForwarderTest {

    final ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json()
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();
    final List<FeedFrame> delivered = new ArrayList<>();
    final FeedFrameSink sink = delivered::add;
    final RealtimeFeedForwarder forwarder = new RealtimeFeedForwarder(sink, objectMapper);

    private static final UUID CATEGORY_ID = UUID.randomUUID();
    private static final List<CategoryLiveCount> COUNTS = List.of(new CategoryLiveCount(CATEGORY_ID, 1));

    @Test
    void added_isForwardedAsLiveAddedWithTheEventJson() throws Exception {
        var card = new LiveFeedCard(UUID.randomUUID(), UUID.randomUUID(), "Live", "Jane", null, 0L,
                Instant.parse("2026-12-13T18:00:00Z"), CATEGORY_ID);
        LiveFeedEvent event = new LiveFeedEvent.Added(6L, card, COUNTS);

        forwarder.deliver(event);

        assertThat(delivered).containsExactly(
                new FeedFrame(6L, "live-added", objectMapper.writeValueAsString(event), false));
        assertThat(delivered.getFirst().json()).startsWith("{\"type\":\"live-added\",\"seq\":6,");
    }

    @Test
    void removed_isForwardedAsLiveRemoved() throws Exception {
        LiveFeedEvent event = new LiveFeedEvent.Removed(7L, UUID.randomUUID(), COUNTS);

        forwarder.deliver(event);

        assertThat(delivered).containsExactly(
                new FeedFrame(7L, "live-removed", objectMapper.writeValueAsString(event), false));
    }

    @Test
    void resynced_isForwardedAsAResyncFrame() {
        forwarder.deliver(new LiveFeedEvent.Resynced(9L));

        assertThat(delivered).containsExactly(
                new FeedFrame(9L, "resync", "{\"type\":\"resync\",\"seq\":9}", true));
    }
}
