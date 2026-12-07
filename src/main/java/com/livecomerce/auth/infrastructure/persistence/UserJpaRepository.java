package com.livecomerce.auth.infrastructure.persistence;

import com.livecomerce.auth.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface UserJpaRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);
    Optional<User> findByPhone(String phone);
    Optional<User> findByProviderAndProviderId(String provider, String providerId);
    Optional<User> findByAlias(String alias);

    /** Keyset page on the primary key, compared as uuid (unsigned bytes) by PostgreSQL. */
    @Query(value = "SELECT id FROM users WHERE role = 'SELLER' AND id > :afterId ORDER BY id LIMIT :limit",
            nativeQuery = true)
    List<UUID> findSellerIdsAfter(@Param("afterId") UUID afterId, @Param("limit") int limit);
}
