package com.livecomerce.live.infrastructure.realtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.livecomerce.live.application.LiveFeedEvent;
import com.livecomerce.live.application.port.in.LiveFeedEventSink;
import com.livecomerce.realtime.FeedFrame;
import com.livecomerce.realtime.FeedFrameSink;
import org.springframework.stereotype.Component;

/**
 * Forwards every feed event, on every instance, to the unified stream ({@code realtime}), already
 * serialized: the {@code data:} JSON is the same the legacy feed stream sends. The legacy registry
 * keeps receiving the same events as another {@link LiveFeedEventSink}.
 */
@Component
class RealtimeFeedForwarder implements LiveFeedEventSink {

    private final FeedFrameSink feedFrameSink;
    private final ObjectMapper  objectMapper;

    RealtimeFeedForwarder(FeedFrameSink feedFrameSink, ObjectMapper objectMapper) {
        this.feedFrameSink = feedFrameSink;
        this.objectMapper  = objectMapper;
    }

    @Override
    public void deliver(LiveFeedEvent event) {
        String json;
        try {
            json = objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize live feed event seq " + event.seq(), e);
        }
        var type = switch (event) {
            case LiveFeedEvent.Added added       -> LiveFeedEvent.Added.TYPE;
            case LiveFeedEvent.Removed removed   -> LiveFeedEvent.Removed.TYPE;
            case LiveFeedEvent.Resynced resynced -> LiveFeedEvent.Resynced.TYPE;
        };
        feedFrameSink.deliver(new FeedFrame(event.seq(), type, json, event instanceof LiveFeedEvent.Resynced));
    }
}
