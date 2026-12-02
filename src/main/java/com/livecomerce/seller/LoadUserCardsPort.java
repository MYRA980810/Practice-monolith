package com.livecomerce.seller;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Implemented by {@code auth}: the public card (name, avatar) of the users in a follow list. */
public interface LoadUserCardsPort {

    /** {@code displayName} and {@code avatarUrl} may be null when the user has none. */
    record UserCard(String displayName, String avatarUrl) {}

    /** Unknown and deactivated users are absent from the result. */
    Map<UUID, UserCard> loadCards(Collection<UUID> userIds);
}
