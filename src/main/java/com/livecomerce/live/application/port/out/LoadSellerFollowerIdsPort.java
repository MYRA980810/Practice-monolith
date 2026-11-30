package com.livecomerce.live.application.port.out;

import java.util.List;
import java.util.UUID;

/** The buyers following a seller account, to notify them when the seller goes live. */
public interface LoadSellerFollowerIdsPort {

    List<UUID> loadFollowerIds(UUID sellerId);
}
