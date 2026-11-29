package com.livecomerce.seller.application.port.in;

import com.livecomerce.seller.application.query.SellerProfileView;

import java.util.UUID;

public interface GetSellerProfileUseCase {

    /** @throws com.livecomerce.seller.application.SellerNotFoundException unknown id, or not a seller */
    SellerProfileView getProfile(UUID sellerId);
}
