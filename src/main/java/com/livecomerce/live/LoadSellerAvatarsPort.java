package com.livecomerce.live;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Implemented by {@code auth}: the avatar of each seller shown on a feed card, in one batch
 * lookup (sibling of {@link LoadSellerNamesPort}; {@code live} never depends on {@code auth}).
 */
public interface LoadSellerAvatarsPort {

    /** Unknown sellers and sellers without an avatar are absent from the result. */
    Map<UUID, String> loadAvatarUrls(Collection<UUID> sellerIds);
}
