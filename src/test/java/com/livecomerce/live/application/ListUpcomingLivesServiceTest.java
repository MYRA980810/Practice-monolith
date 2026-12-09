package com.livecomerce.live.application;

import com.livecomerce.live.application.port.out.LoadLivePort;
import com.livecomerce.live.application.port.out.LoadLivePort.CategoryLiveCount;
import com.livecomerce.live.domain.Live;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ListUpcomingLivesServiceTest {

    private static final Instant CUTOFF = Instant.parse("2026-12-08T11:45:00Z");
    private static final PageRequest PAGE = PageRequest.of(0, 20);

    @Mock LoadLivePort loadLivePort;
    @Mock ScheduledLiveNoShowPolicy noShowPolicy;
    @InjectMocks ListUpcomingLivesService service;

    @Test
    void listUpcoming_passesNoShowCutoffToPort() {
        Page<Live> page = new PageImpl<>(List.of());
        when(noShowPolicy.cutoff()).thenReturn(CUTOFF);
        when(loadLivePort.loadUpcoming(CUTOFF, PAGE)).thenReturn(page);

        assertThat(service.listUpcoming(PAGE)).isSameAs(page);
    }

    @Test
    void listUpcomingByCategory_passesNoShowCutoffToPort() {
        var categoryId = UUID.randomUUID();
        Page<Live> page = new PageImpl<>(List.of());
        when(noShowPolicy.cutoff()).thenReturn(CUTOFF);
        when(loadLivePort.loadUpcomingByCategory(categoryId, CUTOFF, PAGE)).thenReturn(page);

        assertThat(service.listUpcomingByCategory(categoryId, PAGE)).isSameAs(page);
    }

    @Test
    void countUpcomingByCategory_passesNoShowCutoffToPort() {
        var counts = List.of(new CategoryLiveCount(UUID.randomUUID(), 3L));
        when(noShowPolicy.cutoff()).thenReturn(CUTOFF);
        when(loadLivePort.countUpcomingGroupedByCategory(CUTOFF)).thenReturn(counts);

        assertThat(service.countUpcomingByCategory()).isEqualTo(counts);
    }
}
