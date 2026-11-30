package com.livecomerce.auth.infrastructure.persistence;

import com.livecomerce.auth.application.port.out.LoadUserPort;
import com.livecomerce.auth.domain.User;
import com.livecomerce.seller.LoadUserCardsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Cards of the users in a seller-follow list (followers or followed sellers), in one query.
 * Deactivated accounts are left out; the display name follows the live feed's rule
 * ({@link SellerNamesAdapter#displayName}).
 */
@Component
@RequiredArgsConstructor
class FollowUserCardsAdapter implements LoadUserCardsPort {

    private final LoadUserPort loadUserPort;

    @Override
    public Map<UUID, UserCard> loadCards(Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return loadUserPort.loadByIds(userIds).stream()
                .filter(User::isActive)
                .collect(Collectors.toMap(User::getId, FollowUserCardsAdapter::toCard));
    }

    private static UserCard toCard(User user) {
        var name = SellerNamesAdapter.displayName(user);
        return new UserCard(name.isEmpty() ? null : name, user.getAvatarUrl());
    }
}
