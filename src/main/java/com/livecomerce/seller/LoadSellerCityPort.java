package com.livecomerce.seller;

import java.util.Optional;
import java.util.UUID;

/** Implemented by {@code store}: only the city of the seller's default address, nothing else of it. */
public interface LoadSellerCityPort {

    /** Empty when the seller has no default address. */
    Optional<String> loadDefaultAddressCity(UUID sellerId);
}
