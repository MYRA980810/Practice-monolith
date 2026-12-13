package com.livecomerce.live.infrastructure.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.livecomerce.live.application.LiveFeedCard;
import com.livecomerce.live.application.LiveFeedCardAssembler;
import com.livecomerce.live.application.LiveFeedSnapshot;
import com.livecomerce.live.application.port.out.LiveFeedPort;
import com.livecomerce.live.application.port.out.LoadLivePort.CategoryLiveCount;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LiveFeedSnapshotSourceAdapterTest {

    @Mock LiveFeedPort          liveFeedPort;
    @Mock LiveFeedCardAssembler assembler;

    final ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json()
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();

    @Test
    void currentVersion_isTheFeedVersion() {
        when(liveFeedPort.currentVersion()).thenReturn(42L);

        assertThat(adapter().currentVersion()).isEqualTo(42L);
    }

    /** Same data: as the legacy stream's snapshot, viewer counts included. */
    @Test
    void snapshot_isTheLegacySnapshotJsonWithViewerCounts() throws Exception {
        var categoryId = UUID.randomUUID();
        var card = new LiveFeedCard(UUID.randomUUID(), UUID.randomUUID(), "Live", "Jane", null, 0L,
                Instant.parse("2026-12-13T18:00:00Z"), categoryId);
        var stored = new LiveFeedSnapshot(7L, List.of(card), List.of(new CategoryLiveCount(categoryId, 1)));
        var withViewers = new LiveFeedSnapshot(7L, List.of(card.withCurrentViewers(3)), stored.counts());
        when(liveFeedPort.snapshot()).thenReturn(stored);
        when(assembler.withViewerCounts(stored)).thenReturn(withViewers);

        var frame = adapter().snapshot();

        assertThat(frame.version()).isEqualTo(7L);
        assertThat(frame.json()).isEqualTo(objectMapper.writeValueAsString(withViewers));
        assertThat(frame.json()).contains("\"currentViewers\":3");
    }

    private LiveFeedSnapshotSourceAdapter adapter() {
        return new LiveFeedSnapshotSourceAdapter(liveFeedPort, assembler, objectMapper);
    }
}
