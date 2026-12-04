package com.livecomerce.live;

import jakarta.annotation.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Implemented by {@code auth}: the name and avatar of each seller on a page of feed cards, from
 * one load of the sellers' users ({@code live} never depends on {@code auth}). Used by the paged
 * feed listings; the stream cards only need names ({@link LoadSellerNamesPort}).
 */
public interface LoadSellerCardsPort {

    /**
     * {@code name} follows the {@link LoadSellerNamesPort} rule and is null when the seller has no
     * usable name; {@code avatarUrl} is null when the seller has no avatar.
     */
    record SellerCard(@Nullable String name, @Nullable String avatarUrl) {}

    /** Unknown sellers are absent from the result. */
    Map<UUID, SellerCard> loadCards(Collection<UUID> sellerIds);
}
