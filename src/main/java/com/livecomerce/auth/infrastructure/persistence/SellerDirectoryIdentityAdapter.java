package com.livecomerce.auth.infrastructure.persistence;

import com.livecomerce.auth.application.port.out.LoadUserPort;
import com.livecomerce.auth.domain.Role;
import com.livecomerce.auth.domain.User;
import com.livecomerce.seller.LoadSellerDirectoryIdentityPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Identity of a seller for the {@code seller} directory read-model. Unlike the public profile
 * ({@link SellerProfileIdentityAdapter}), deactivated and incomplete sellers are returned too, as
 * not eligible, so the directory hides their existing row instead of keeping it listed. The display
 * name follows the live feed's rule ({@link SellerNamesAdapter#displayName}).
 */
@Component
@RequiredArgsConstructor
class SellerDirectoryIdentityAdapter implements LoadSellerDirectoryIdentityPort {

    private final LoadUserPort loadUserPort;

    @Override
    public Optional<SellerDirectoryIdentity> loadIdentity(UUID sellerId) {
        return loadUserPort.loadById(sellerId)
                .filter(user -> user.getRole() == Role.SELLER)
                .map(SellerDirectoryIdentityAdapter::toIdentity);
    }

    @Override
    public List<UUID> listSellerIds(UUID afterId, int limit) {
        return loadUserPort.loadSellerIdsAfter(afterId, limit);
    }

    private static SellerDirectoryIdentity toIdentity(User user) {
        var name = SellerNamesAdapter.displayName(user);
        return new SellerDirectoryIdentity(name.isEmpty() ? null : name, user.getAvatarUrl(), user.getAlias(),
                user.getFirstName(), user.getLastName(), user.isActive() && user.isProfileComplete(),
                user.getCreatedAt());
    }
}
