package com.livecomerce.auth.domain;

import java.util.UUID;

/**
 * Internal to {@code auth}: something the seller directory shows or filters on (role, active flag,
 * profile completion, alias, names, avatar) may have changed for this SELLER user. Carries only the
 * id; the listener re-reads the user, so delivery order and duplicates do not matter.
 */
public record SellerIdentityChangedEvent(UUID sellerId) {}
