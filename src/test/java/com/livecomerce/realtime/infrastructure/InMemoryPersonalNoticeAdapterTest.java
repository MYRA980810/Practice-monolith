package com.livecomerce.realtime.infrastructure;

import com.livecomerce.realtime.PersonalNotice;
import com.livecomerce.realtime.application.port.in.DeliverPersonalNoticeUseCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class InMemoryPersonalNoticeAdapterTest {

    @Mock DeliverPersonalNoticeUseCase sink;

    @Test
    void publish_deliversDirectlyToTheLocalSink() {
        var notice = new PersonalNotice(UUID.randomUUID(), UUID.randomUUID(), 5L, "live-started", null,
                OffsetDateTime.now(), false, Map.of("type", "live-started"));

        new InMemoryPersonalNoticeAdapter(sink).publish(notice);

        verify(sink).deliverNotice(notice);
    }
}
