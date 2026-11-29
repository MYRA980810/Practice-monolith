package com.livecomerce.cart.api;

import com.livecomerce.cart.application.port.in.GetCombinedCartViewUseCase.StoreCartView;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

record StoreCartResponse(UUID storeId, List<CartLineResponse> lines, BigDecimal serviceFee) {

    static StoreCartResponse from(StoreCartView view) {
        return new StoreCartResponse(
                view.storeId(),
                view.lines().stream().map(CartLineResponse::from).toList(),
                view.serviceFee());
    }
}
