package com.livecomerce.auth.infrastructure.persistence;

import com.livecomerce.auth.application.port.out.LoadUserPort;
import com.livecomerce.auth.domain.Role;
import com.livecomerce.auth.domain.User;
import com.livecomerce.seller.LoadSellerIdentityPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Public identity of a seller for the {@code seller} profile. Only active SELLER users have one:
 * buyers, users still choosing a role and deactivated accounts are treated as unknown ids.
 * The display name follows the live feed's rule ({@link SellerNamesAdapter#displayName}).
 */
@Component
@RequiredArgsConstructor
class SellerProfileIdentityAdapter implements LoadSellerIdentityPort {

    private final LoadUserPort loadUserPort;

    @Override
    public Optional<SellerIdentity> loadSeller(UUID sellerId) {
        return loadUserPort.loadById(sellerId)
                .filter(user -> user.getRole() == Role.SELLER && user.isActive())
                .map(SellerProfileIdentityAdapter::toIdentity);
    }

    private static SellerIdentity toIdentity(User user) {
        var name = SellerNamesAdapter.displayName(user);
        return new SellerIdentity(name.isEmpty() ? null : name, user.getAvatarUrl());
    }
}
