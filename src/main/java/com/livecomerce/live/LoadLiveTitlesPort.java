package com.livecomerce.live;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Owned and implemented by {@code live}, called by {@code review} (the live a reviewed order was
 * bought in). Unlike the consumer-owned ports in this package, it is owned by the provider: a
 * {@code review}-owned port implemented here would make {@code live} depend on {@code review},
 * closing the cycle {@code review → store → live → review}.
 */
public interface LoadLiveTitlesPort {

    /** One query for all ids, whatever the lives' status; unknown ids are absent from the result. */
    Map<UUID, String> loadTitles(Collection<UUID> liveIds);
}
