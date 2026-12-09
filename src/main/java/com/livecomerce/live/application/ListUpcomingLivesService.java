package com.livecomerce.live.application;

import com.livecomerce.live.application.port.in.ListUpcomingLivesUseCase;
import com.livecomerce.live.application.port.out.LoadLivePort;
import com.livecomerce.live.application.port.out.LoadLivePort.CategoryLiveCount;
import com.livecomerce.live.domain.Live;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ListUpcomingLivesService implements ListUpcomingLivesUseCase {

    private final LoadLivePort              loadLivePort;
    private final ScheduledLiveNoShowPolicy noShowPolicy;

    @Override
    public Page<Live> listUpcoming(Pageable pageable) {
        return loadLivePort.loadUpcoming(noShowPolicy.cutoff(), pageable);
    }

    @Override
    public Page<Live> listUpcomingByCategory(UUID categoryId, Pageable pageable) {
        return loadLivePort.loadUpcomingByCategory(categoryId, noShowPolicy.cutoff(), pageable);
    }

    @Override
    public List<CategoryLiveCount> countUpcomingByCategory() {
        return loadLivePort.countUpcomingGroupedByCategory(noShowPolicy.cutoff());
    }
}
