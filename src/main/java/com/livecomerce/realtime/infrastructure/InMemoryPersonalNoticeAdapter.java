package com.livecomerce.realtime.infrastructure;

import com.livecomerce.realtime.PersonalNotice;
import com.livecomerce.realtime.PersonalNoticePublisher;
import com.livecomerce.realtime.application.port.in.DeliverPersonalNoticeUseCase;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Single-instance twin of the Redis adapter for the {@code local} profile: delivers directly, no Pub/Sub. */
@Component
@Profile("local")
class InMemoryPersonalNoticeAdapter implements PersonalNoticePublisher {

    private final DeliverPersonalNoticeUseCase sink;

    InMemoryPersonalNoticeAdapter(DeliverPersonalNoticeUseCase sink) {
        this.sink = sink;
    }

    @Override
    public void publish(PersonalNotice notice) {
        sink.deliverNotice(notice);
    }
}
