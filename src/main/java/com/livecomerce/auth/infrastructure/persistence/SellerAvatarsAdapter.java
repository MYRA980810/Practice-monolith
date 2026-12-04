package com.livecomerce.auth.infrastructure.persistence;

import com.livecomerce.auth.application.port.out.LoadUserPort;
import com.livecomerce.auth.domain.User;
import com.livecomerce.live.LoadSellerAvatarsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Avatars of the sellers on a page of live feed cards, in one query. */
@Component
@RequiredArgsConstructor
class SellerAvatarsAdapter implements LoadSellerAvatarsPort {

    private final LoadUserPort loadUserPort;

    @Override
    public Map<UUID, String> loadAvatarUrls(Collection<UUID> sellerIds) {
        if (sellerIds.isEmpty()) {
            return Map.of();
        }
        // Sellers without a usable avatar are omitted, like unknown ids: callers render null.
        return loadUserPort.loadByIds(sellerIds).stream()
                .filter(user -> user.getAvatarUrl() != null && !user.getAvatarUrl().isBlank())
                .collect(Collectors.toMap(User::getId, User::getAvatarUrl));
    }
}
