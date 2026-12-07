package com.livecomerce.auth.application.port.out;

import com.livecomerce.auth.domain.User;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LoadUserPort {
    Optional<User> loadByEmail(String email);
    Optional<User> loadByPhone(String phone);
    Optional<User> loadById(UUID id);
    List<User> loadByIds(Collection<UUID> ids);
    Optional<User> loadByProvider(String provider, String providerId);
    Optional<User> loadByAlias(String alias);

    /** Up to {@code limit} SELLER user ids greater than {@code afterId}, in ascending uuid order. */
    List<UUID> loadSellerIdsAfter(UUID afterId, int limit);
}
