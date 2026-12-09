package com.livecomerce.live.application.port.in;

import com.livecomerce.live.application.port.out.LoadLivePort.CategoryLiveCount;
import com.livecomerce.live.domain.Live;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * The buyer's Upcoming feed: SCHEDULED lives with a {@code scheduledAt} that is not overdue
 * beyond the no-show grace period.
 */
public interface ListUpcomingLivesUseCase {

    Page<Live> listUpcoming(Pageable pageable);

    Page<Live> listUpcomingByCategory(UUID categoryId, Pageable pageable);

    /** Upcoming lives per category, with the same filter as {@link #listUpcoming}. */
    List<CategoryLiveCount> countUpcomingByCategory();
}
