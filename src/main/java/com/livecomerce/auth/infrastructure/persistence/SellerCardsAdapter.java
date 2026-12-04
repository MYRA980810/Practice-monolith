package com.livecomerce.auth.infrastructure.persistence;

import com.livecomerce.auth.application.port.out.LoadUserPort;
import com.livecomerce.auth.domain.User;
import com.livecomerce.live.LoadSellerCardsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Name and avatar of the sellers on a page of live feed cards, in one query. The name uses the
 * same rule as {@link SellerNamesAdapter#displayName} so a seller is named the same everywhere.
 */
@Component
@RequiredArgsConstructor
class SellerCardsAdapter implements LoadSellerCardsPort {

    private final LoadUserPort loadUserPort;

    @Override
    public Map<UUID, SellerCard> loadCards(Collection<UUID> sellerIds) {
        if (sellerIds.isEmpty()) {
            return Map.of();
        }
        return loadUserPort.loadByIds(sellerIds).stream()
                .collect(Collectors.toMap(User::getId, SellerCardsAdapter::toCard));
    }

    private static SellerCard toCard(User user) {
        var name = SellerNamesAdapter.displayName(user);
        var avatar = user.getAvatarUrl();
        return new SellerCard(
                name.isEmpty() ? null : name,
                avatar == null || avatar.isBlank() ? null : avatar);
    }
}
