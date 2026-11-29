package com.livecomerce.store.infrastructure.persistence;

import com.livecomerce.seller.LoadSellerCityPort;
import com.livecomerce.store.application.port.out.SellerAddressPort;
import com.livecomerce.store.domain.SellerAddress;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** Public seller profile: only the city of the default {@code SellerAddress} leaves this module. */
@Component
@RequiredArgsConstructor
class SellerProfileCityAdapter implements LoadSellerCityPort {

    private final SellerAddressPort sellerAddressPort;

    @Override
    public Optional<String> loadDefaultAddressCity(UUID sellerId) {
        return sellerAddressPort.loadDefaultByUserId(sellerId).map(SellerAddress::getCity);
    }
}
