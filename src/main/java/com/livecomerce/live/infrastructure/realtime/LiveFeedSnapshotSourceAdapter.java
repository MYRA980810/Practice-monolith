package com.livecomerce.live.infrastructure.realtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.livecomerce.live.application.LiveFeedCardAssembler;
import com.livecomerce.live.application.port.out.LiveFeedPort;
import com.livecomerce.realtime.FeedSnapshotFrame;
import com.livecomerce.realtime.FeedSnapshotSource;
import org.springframework.stereotype.Component;

/**
 * The feed snapshot for the unified stream: the same JSON (viewer counts filled at read time) the
 * legacy {@code /api/lives/feed/stream} sends in its {@code snapshot} event.
 */
@Component
class LiveFeedSnapshotSourceAdapter implements FeedSnapshotSource {

    private final LiveFeedPort          liveFeedPort;
    private final LiveFeedCardAssembler assembler;
    private final ObjectMapper          objectMapper;

    LiveFeedSnapshotSourceAdapter(LiveFeedPort liveFeedPort, LiveFeedCardAssembler assembler, ObjectMapper objectMapper) {
        this.liveFeedPort = liveFeedPort;
        this.assembler    = assembler;
        this.objectMapper = objectMapper;
    }

    @Override
    public long currentVersion() {
        return liveFeedPort.currentVersion();
    }

    @Override
    public FeedSnapshotFrame snapshot() {
        var snapshot = assembler.withViewerCounts(liveFeedPort.snapshot());
        try {
            return new FeedSnapshotFrame(snapshot.version(), objectMapper.writeValueAsString(snapshot));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize the live feed snapshot", e);
        }
    }
}
